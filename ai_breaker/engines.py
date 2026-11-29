from __future__ import annotations

from typing import Any
import httpx

from .config import settings

class EngineError(RuntimeError):
    pass

class LocalEngine:
    name = "local"

    async def run(self, payload: dict[str, Any]) -> dict[str, Any]:
        text = str(payload.get("input", "")).strip()
        if not text:
            raise ValueError("Поле 'input' не должно быть пустым")
        return {
            "engine": self.name,
            "status": "ok",
            "result": text,
            "message": "Запрос обработан локальным базовым движком",
        }

class RemoteEngine:
    name = "remote"

    async def run(self, payload: dict[str, Any]) -> dict[str, Any]:
        if not settings.remote_url:
            raise EngineError("AI_BREAKER_REMOTE_URL не задан")
        try:
            async with httpx.AsyncClient(timeout=settings.timeout) as client:
                response = await client.post(settings.remote_url, json=payload)
                response.raise_for_status()
                data = response.json()
        except (httpx.HTTPError, ValueError) as exc:
            raise EngineError(f"Удалённый движок недоступен: {exc}") from exc
        return {"engine": self.name, "status": "ok", "result": data}

class EngineManager:
    def __init__(self) -> None:
        self.local = LocalEngine()
        self.remote = RemoteEngine()

    async def run(self, payload: dict[str, Any]) -> dict[str, Any]:
        selected = settings.engine.lower()
        if selected == "local":
            return await self.local.run(payload)
        if selected == "remote":
            return await self.remote.run(payload)
        if selected == "both":
            local_result = await self.local.run(payload)
            try:
                remote_result = await self.remote.run(payload)
                remote_status = remote_result
            except EngineError as exc:
                remote_status = {"engine": "remote", "status": "unavailable", "error": str(exc)}
            return {"status": "ok", "results": [local_result, remote_status]}
        raise ValueError("AI_BREAKER_ENGINE должен быть local, remote или both")
