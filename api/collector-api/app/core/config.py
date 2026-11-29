from functools import lru_cache

from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    cors_allowed_origins: str = "http://localhost:4300"

    kafka_bootstrap_servers: str = "localhost:29093"
    content_collected_topic: str = "nexo.content.collected"
    kafka_security_protocol: str = "PLAINTEXT"
    kafka_sasl_mechanism: str = ""
    kafka_sasl_username: str = ""
    kafka_sasl_password: str = ""

    authentication_service_base_url: str = "http://localhost:8090"
    topic_service_base_url: str = "http://localhost:8092"
    subscription_service_base_url: str = "http://localhost:8093"
    content_service_base_url: str = "http://localhost:8094"
    ai_service_base_url: str = "http://localhost:8096"

    authentication_service_client_id: str = "c0000000-0000-0000-0000-000000000001"
    authentication_service_client_secret: str = "nexo-collector-dev-secret"

    jwks_url: str = "http://localhost:8090/.well-known/json-web-key-set.json"
    jwt_issuer: str = "nexo-authentication"
    manage_authority: str = "PIPELINE_MANAGE"
    read_authority: str = "PIPELINE_READ"
    request_authority: str = "COLLECTION_REQUEST"
    source_authority: str = "TOPIC_MANAGE"
    max_requested_topics: int = 20

    newsapi_key: str = ""

    collect_cron: str = "*/30 * * * *"
    # Run the schedule in a single replica: with several, set it to false everywhere but one.
    scheduler_enabled: bool = True
    only_subscribed_topics: bool = True
    max_age_hours: int = 72
    topic_concurrency: int = 4
    extraction_concurrency: int = 8
    http_timeout_seconds: float = 20.0
    min_text_chars: int = 400
    user_agent: str = "NexoBot/1.0 (+https://nexo.local/bot)"

    # /metrics needs these HTTP Basic credentials; with no password the endpoint is not served at all.
    monitoring_username: str = "prometheus"
    monitoring_password: str = ""
    docs_enabled: bool = False
    max_request_bytes: int = 1_000_000
    log_json: bool = False


@lru_cache
def get_settings() -> Settings:
    return Settings()
