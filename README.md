# AI BREAKER 3.0

AI BREAKER 3.0 — локальный запуск с поддержкой двух движков.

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

## Переменные окружения
Скопируйте `.env.example` в `.env` и задайте параметры при необходимости.

## API
После запуска сервера доступны `/health` и `/run`.
