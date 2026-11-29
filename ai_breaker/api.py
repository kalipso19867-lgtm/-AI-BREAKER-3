from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

from .config import settings
from .engines import EngineManager, EngineError

app = FastAPI(title="AI BREAKER 3.0", version="3.0.0")
manager = EngineManager()

class RunRequest(BaseModel):
    input: str = Field(min_length=1, max_length=20000)

@app.get("/health")
async def health():
    return {
        "status": "ok",
        "name": "AI BREAKER 3.0",
        "mode": settings.mode,
        "engine": settings.engine,
    }

@app.post("/run")
async def run_task(request: RunRequest):
    try:
        return await manager.run(request.model_dump())
    except (ValueError, EngineError) as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
