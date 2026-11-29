from pydantic_settings import BaseSettings, SettingsConfigDict

class Settings(BaseSettings):
    mode: str = "local"
    engine: str = "both"
    remote_url: str = ""
    timeout: float = 20.0
    host: str = "127.0.0.1"
    port: int = 8000

    model_config = SettingsConfigDict(
        env_prefix="AI_BREAKER_",
        env_file=".env",
        extra="ignore",
    )

settings = Settings()
