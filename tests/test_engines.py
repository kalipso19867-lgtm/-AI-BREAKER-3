import pytest

from ai_breaker.engines import LocalEngine

@pytest.mark.asyncio
async def test_local_engine_returns_input():
    result = await LocalEngine().run({"input": "hello"})
    assert result["status"] == "ok"
    assert result["result"] == "hello"

@pytest.mark.asyncio
async def test_local_engine_rejects_empty_input():
    with pytest.raises(ValueError):
        await LocalEngine().run({"input": "  "})
