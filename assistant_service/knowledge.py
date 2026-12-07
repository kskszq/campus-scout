"""RAG over the platform help articles packaged with the assistant."""

import asyncio
from pathlib import Path

from langchain_core.documents import Document
from langchain_core.vectorstores import InMemoryVectorStore
from openai import OpenAIError

from .campus_api import CampusError


class PlatformKnowledge:
    def __init__(self, embeddings):
        self.store = InMemoryVectorStore(embeddings)
        self.index_lock = asyncio.Lock()
        self.ready = False

    async def search(self, question: str) -> list[dict]:
        try:
            if not self.ready:
                async with self.index_lock:
                    if not self.ready:
                        content = Path(__file__).with_name("platform_faq.md").read_text(encoding="utf-8")
                        articles = []
                        for section in content.strip().removeprefix("## ").split("\n## "):
                            heading, _, body = section.partition("\n")
                            articles.append(Document(page_content=body.strip(), metadata={"title": heading}))
                        await self.store.aadd_documents(articles)
                        self.ready = True
            documents = await self.store.asimilarity_search(question, k=2)
        except OpenAIError as exc:
            raise CampusError("平台帮助暂时无法检索，请稍后再试。", 503) from exc

        return [{"title": doc.metadata["title"], "content": doc.page_content} for doc in documents]
