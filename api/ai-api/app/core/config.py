from functools import lru_cache

from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    gemini_api_key: str = ""
    gemini_model: str = "gemini-3.5-flash"
    gemini_fallback_models: str = "gemini-3.6-flash,gemini-3.5-flash-lite,gemini-3.1-flash-lite"
    embedding_model: str = "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2"
    embedding_dim: int = 384
    # Exact model commit, so a new upload to the hub can never change the vectors under our feet.
    embedding_model_revision: str = "e8f8c211226b894fcb81acc59f3b34ba3efd5f42"
    summary_language: str = "es"
    max_input_chars: int = 8000
    llm_concurrency: int = 4
    llm_requests_per_minute: int = 10
    llm_cooldown_seconds: int = 120
    llm_unavailable_cooldown_seconds: int = 60
    llm_timeout_seconds: float = 20
    brief_timeout_seconds: float = 70
    brief_max_input_chars: int = 24000
    brief_min_text_chars: int = 6000

    # /metrics needs these HTTP Basic credentials; with no password the endpoint is not served at all.
    monitoring_username: str = "prometheus"
    monitoring_password: str = ""
    # Swagger UI and the OpenAPI document are only for development.
    docs_enabled: bool = False
    # Largest request body accepted, in bytes.
    max_request_bytes: int = 2_000_000
    log_json: bool = False

    jwks_url: str = "http://localhost:8090/.well-known/json-web-key-set.json"
    jwt_issuer: str = "nexo-authentication"
    required_authority: str = "AI_ANALYZE"

    @property
    def model_chain(self) -> list[str]:
        chain = [self.gemini_model] + [m.strip() for m in self.gemini_fallback_models.split(",")]
        return list(dict.fromkeys(m for m in chain if m))

    @property
    def llm_enabled(self) -> bool:
        return bool(self.gemini_api_key)


@lru_cache
def get_settings() -> Settings:
    return Settings()
