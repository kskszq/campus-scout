"""The assistant's allowlisted calls to the existing Spring Boot application."""

from typing import Any

import httpx


class CampusError(Exception):
    def __init__(self, message: str, status: int = 422):
        super().__init__(message)
        self.status = status


class CampusApi:
    def __init__(self, client: httpx.AsyncClient, token: str):
        self.client = client
        self.token = token

    async def request(self, method: str, path: str, **kwargs: Any) -> Any:
        try:
            response = await self.client.request(
                method, path, headers={"Authorization": self.token}, **kwargs
            )
        except httpx.RequestError as exc:
            raise CampusError("校园优选后端暂时不可用，请稍后再试。", 503) from exc

        if response.status_code in (401, 403):
            raise CampusError("请先登录校园优选。", 401)
        if response.status_code == 429:
            raise CampusError("查询过于频繁，请稍后再试。", 429)
        if response.is_error:
            raise CampusError("校园优选后端暂时不可用，请稍后再试。", 503)

        try:
            payload = response.json()
        except ValueError as exc:
            raise CampusError("校园优选后端响应异常。", 503) from exc
        if not isinstance(payload, dict) or "success" not in payload:
            raise CampusError("校园优选后端响应异常。", 503)
        if not payload["success"]:
            raise CampusError(payload.get("errorMsg") or "操作未完成。")
        return payload.get("data")

    async def user_id(self) -> int:
        user = await self.request("GET", "/user/me")
        if not isinstance(user, dict) or not isinstance(user.get("id"), int):
            raise CampusError("请先登录校园优选。", 401)
        return user["id"]

    async def create_appointment(self, request_id: str, shop_id: int, visit_at: str) -> dict:
        result = await self.request(
            "POST", "/customer-assistant/appointments",
            json={"requestId": request_id, "shopId": shop_id, "visitAt": visit_at},
        )
        if not isinstance(result, dict) or "id" not in result:
            raise CampusError("暂时无法确认预约结果，请重试。", 503)
        return result
