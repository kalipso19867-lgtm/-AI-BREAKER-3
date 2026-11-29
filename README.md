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

## Бесплатный удалённый движок Groq (рекомендуется для старта)
1. Создайте аккаунт и API-ключ: https://console.groq.com/keys.
2. В Railway → Variables добавьте `GROQ_API_KEY`.
3. Необязательно задайте `GROQ_MODEL=openai/gpt-oss-120b` (значение по умолчанию).

При наличии `GROQ_API_KEY` Remote Engine использует Groq Responses API. У Groq есть бесплатный план с ограничениями по запросам и токенам; лимиты могут меняться. Ключ Groq имеет приоритет над `OPENAI_API_KEY`.

## Подключение OpenAI
Задайте секреты в окружении сервера (например, Railway → Variables):
- `OPENAI_API_KEY` — секретный API-ключ OpenAI; никогда не помещайте его в GitHub, Android-приложение или публичные сообщения.
- `OPENAI_MODEL` — необязательное имя доступной модели; по умолчанию `gpt-5.5`.

Когда `OPENAI_API_KEY` задан, Remote Engine использует OpenAI Responses API. Если ключ отсутствует, движок может использовать пользовательский endpoint из `AI_BREAKER_REMOTE_URL`.

## API
После запуска сервера доступны `/health`, `/run` и интерактивная документация `/docs`.
