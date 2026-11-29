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
    api_url = "https://api.openai.com/v1/responses"
    groq_api_url = "https://api.groq.com/openai/v1/responses"

    async def run(self, payload: dict[str, Any]) -> dict[str, Any]:
        user_input = str(payload.get("input", "")).strip()
        if not user_input:
            raise ValueError("Поле 'input' не должно быть пустым")

        # Groq has priority when configured; its Responses API is OpenAI-compatible.
        if settings.groq_api_key:
            headers = {
                "Authorization": f"Bearer {settings.groq_api_key}",
                "Content-Type": "application/json",
            }
            body = {"model": settings.groq_model, "input": user_input}
            try:
                async with httpx.AsyncClient(timeout=settings.timeout) as client:
                    response = await client.post(self.groq_api_url, headers=headers, json=body)
                    response.raise_for_status()
                    data = response.json()
            except httpx.HTTPStatusError as exc:
                detail = exc.response.text[:1000]
                raise EngineError(f"Groq API вернул HTTP {exc.response.status_code}: {detail}") from exc
            except (httpx.HTTPError, ValueError) as exc:
                raise EngineError(f"Ошибка соединения с Groq API: {exc}") from exc

            output_text = data.get("output_text")
            if not output_text:
                chunks: list[str] = []
                for item in data.get("output", []):
                    if item.get("type") == "message":
                        for content in item.get("content", []):
                            if content.get("type") == "output_text":
                                chunks.append(content.get("text", ""))
                output_text = "\n".join(part for part in chunks if part)
            if not output_text:
                raise EngineError("Groq API ответил, но текст ответа не найден")
            return {
                "engine": self.name,
                "status": "ok",
                "provider": "groq",
                "model": data.get("model", settings.groq_model),
                "result": output_text,
                "response_id": data.get("id"),
            }

        # Fall back to OpenAI if no Groq key is configured.
        if settings.openai_api_key:
            headers = {
                "Authorization": f"Bearer {settings.openai_api_key}",
                "Content-Type": "application/json",
            }
            body = {"model": settings.openai_model, "input": user_input}
            try:
                async with httpx.AsyncClient(timeout=settings.timeout) as client:
                    response = await client.post(self.api_url, headers=headers, json=body)
                    response.raise_for_status()
                    data = response.json()
            except httpx.HTTPStatusError as exc:
                detail = exc.response.text[:1000]
                raise EngineError(f"OpenAI API вернул HTTP {exc.response.status_code}: {detail}") from exc
            except (httpx.HTTPError, ValueError) as exc:
                raise EngineError(f"Ошибка соединения с OpenAI API: {exc}") from exc

            output_text = data.get("output_text")
            if not output_text:
                chunks: list[str] = []
                for item in data.get("output", []):
                    if item.get("type") == "message":
                        for content in item.get("content", []):
                            if content.get("type") == "output_text":
                                chunks.append(content.get("text", ""))
                output_text = "\n".join(part for part in chunks if part)
            if not output_text:
                raise EngineError("OpenAI API ответил, но текст ответа не найден")
            return {
                "engine": self.name,
                "status": "ok",
                "provider": "openai",
                "model": data.get("model", settings.openai_model),
                "result": output_text,
                "response_id": data.get("id"),
            }

        # Keep the generic remote endpoint for custom/self-hosted engines.
        if not settings.remote_url:
            raise EngineError("Не задан OPENAI_API_KEY или AI_BREAKER_REMOTE_URL")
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
