"""Same-origin API for the Campus Scout customer assistant."""

import asyncio
from contextlib import asynccontextmanager
import json
import os
from typing import Annotated
from uuid import UUID, uuid4

from fastapi import FastAPI, Header, Request
from fastapi.responses import JSONResponse
import httpx
from langchain.messages import AIMessage, HumanMessage, ToolMessage
from langchain_openai import ChatOpenAI, OpenAIEmbeddings
from langgraph.errors import GraphRecursionError
from openai import OpenAIError
from pydantic import BaseModel, StringConstraints
from redis.asyncio import Redis
from redis.exceptions import LockError, RedisError

from .campus_api import CampusApi, CampusError
from .graph import AssistantContext, answer_text, build_graph
from .knowledge import PlatformKnowledge

REDIS_PREFIX = "campus-scout:assistant"
CHAT_TTL = 86400
DRAFT_TTL = 900
RATE_LIMIT = """
local count = redis.call('INCR', KEYS[1])
if count == 1 then redis.call('EXPIRE', KEYS[1], 60) end
return count
"""


@asynccontextmanager
async def lifespan(app: FastAPI):
    api_key = os.environ["CAMPUS_ASSISTANT_API_KEY"]
    base_url = os.environ["CAMPUS_ASSISTANT_BASE_URL"]
    model = ChatOpenAI(
        api_key=api_key,
        base_url=base_url,
        model=os.getenv("CAMPUS_ASSISTANT_MODEL", "qwen-plus"),
        temperature=0,
        max_tokens=1200,
        timeout=18,
        max_retries=0,
    )
    app.state.graph = build_graph(model)
    app.state.knowledge = PlatformKnowledge(OpenAIEmbeddings(
        api_key=api_key,
        base_url=base_url,
        model=os.getenv("CAMPUS_ASSISTANT_EMBEDDING_MODEL", "text-embedding-v4"),
        check_embedding_ctx_length=False,
        chunk_size=8,
        request_timeout=8,
        max_retries=0,
    ))
    app.state.redis = Redis.from_url(
        os.getenv("CAMPUS_ASSISTANT_REDIS_URL", "redis://127.0.0.1:6379/0"),
        decode_responses=True,
        socket_connect_timeout=3,
        socket_timeout=3,
    )
    try:
        async with httpx.AsyncClient(
            base_url=os.getenv("CAMPUS_ASSISTANT_JAVA_URL", "http://127.0.0.1:8081"),
            timeout=5,
            trust_env=False,
        ) as client:
            app.state.campus_http = client
            yield
    finally:
        await app.state.redis.aclose()


app = FastAPI(lifespan=lifespan)
AuthHeader = Annotated[str | None, Header(alias="Authorization")]


class ChatRequest(BaseModel):
    message: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=800)]
    conversation_id: UUID | None = None


class ConfirmRequest(BaseModel):
    conversation_id: UUID
    request_id: UUID


@app.exception_handler(CampusError)
async def campus_error(_request: Request, exc: CampusError):
    return JSONResponse({"detail": str(exc)}, status_code=exc.status)


@app.exception_handler(LockError)
async def busy(_request: Request, _exc: LockError):
    return JSONResponse({"detail": "当前会话正在处理，请稍后重试。"}, status_code=409)


@app.exception_handler(RedisError)
@app.exception_handler(OpenAIError)
@app.exception_handler(GraphRecursionError)
@app.exception_handler(TimeoutError)
async def temporarily_unavailable(_request: Request, _exc: Exception):
    return JSONResponse({"detail": "智能客服暂时不可用，请稍后重试。"}, status_code=503)


async def authorize(request: Request, token: str | None) -> tuple[CampusApi, int]:
    if not token or len(token) > 256:
        raise CampusError("请先登录校园优选。", 401)
    api = CampusApi(request.app.state.campus_http, token)
    user_id = await api.user_id()
    return api, user_id


def get_draft(messages: list) -> dict | None:
    proposals = [
        message.artifact for message in messages
        if isinstance(message, ToolMessage) and isinstance(message.artifact, dict)
        and message.artifact.get("kind") == "appointment"
    ]
    if proposals and all(proposal == proposals[0] for proposal in proposals):
        draft = proposals[0]
        return {
            "requestId": str(uuid4()),
            "shopId": draft["shopId"],
            "shopName": draft["shopName"],
            "visitAt": draft["visitAt"],
        }
    return None


@app.post("/chat")
async def chat(body: ChatRequest, request: Request, token: AuthHeader = None):
    campus, user_id = await authorize(request, token)
    redis = request.app.state.redis
    hits = await redis.eval(RATE_LIMIT, 1, f"{REDIS_PREFIX}:rate:{user_id}")
    if hits > 12:
        raise CampusError("发送消息过于频繁，请稍后重试。", 429)

    conversation_id = body.conversation_id or uuid4()
    key = f"{REDIS_PREFIX}:{user_id}:{conversation_id}"
    async with redis.lock(f"{key}:lock", timeout=50, blocking_timeout=0):
        history = json.loads(await redis.get(f"{key}:history") or "[]")
        input_messages = []
        for turn in history:
            input_messages.extend([HumanMessage(content=turn["user"]), AIMessage(content=turn["assistant"])])
        input_messages.append(HumanMessage(content=body.message))

        result = await asyncio.wait_for(
            request.app.state.graph.ainvoke(
                {"messages": input_messages},
                {"recursion_limit": 9},
                context=AssistantContext(campus, request.app.state.knowledge),
            ),
            timeout=40,
        )
        generated = result["messages"][len(input_messages):]
        answer = answer_text(generated[-1]) if generated and isinstance(generated[-1], AIMessage) else ""
        if not answer:
            raise CampusError("客服暂未生成回复，请重试。", 503)

        draft = get_draft(generated)
        history = [*history, {"user": body.message, "assistant": answer}][-8:]
        async with redis.pipeline(transaction=True) as update:
            update.set(f"{key}:history", json.dumps(history, ensure_ascii=False), ex=CHAT_TTL)
            if draft:
                update.set(f"{key}:draft", json.dumps(draft, ensure_ascii=False), ex=DRAFT_TTL)
            else:
                update.delete(f"{key}:draft")
            await update.execute()

    return {"conversation_id": conversation_id, "answer": answer, "appointment": draft}


@app.post("/appointments/confirm")
async def confirm(body: ConfirmRequest, request: Request, token: AuthHeader = None):
    campus, user_id = await authorize(request, token)
    redis = request.app.state.redis
    key = f"{REDIS_PREFIX}:{user_id}:{body.conversation_id}"
    async with redis.lock(f"{key}:lock", timeout=50, blocking_timeout=0):
        draft = json.loads(await redis.get(f"{key}:draft") or "null")
        if not draft or draft["requestId"] != str(body.request_id):
            raise CampusError("预约草稿已失效，请在聊天中重新发起预约。", 409)
        # Keep the draft until expiry to allow a retry after a lost response.
        # Spring Boot uses the request ID and the current user as its unique key.
        return await campus.create_appointment(draft["requestId"], draft["shopId"], draft["visitAt"])
