# AI BREAKER 3.0

AI BREAKER 3.0 — API с локальным базовым движком и подключаемым удалённым AI-движком.

## Текущая конфигурация
- Mode: `local`
- Engine: `both`
- Tests: `all`

## Быстрый старт
```bash
python -m venv .venv
# Windows: .venv\\Scripts\\activate
# Linux/macOS: source .venv/bin/activate
pip install -e ".[dev]"
pytest
python -m ai_breaker
```

## Подключение OpenAI
Задайте секреты в окружении сервера (например, Railway → Variables):
- `OPENAI_API_KEY` — секретный API-ключ OpenAI; никогда не помещайте его в GitHub, Android-приложение или публичные сообщения.
- `OPENAI_MODEL` — необязательное имя доступной модели; по умолчанию `gpt-5.5`.

Когда `OPENAI_API_KEY` задан, Remote Engine использует OpenAI Responses API. Если ключ отсутствует, движок может использовать пользовательский endpoint из `AI_BREAKER_REMOTE_URL`.

## API
После запуска сервера доступны `/health`, `/run` и интерактивная документация `/docs`.
