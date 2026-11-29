import asyncio
import json
import logging
import time
from datetime import datetime

import httpx
from aiokafka import AIOKafkaProducer

from ..core.config import Settings
from ..domain.models import Document, Source, Topic
from .discovery import PageInfo

log = logging.getLogger(__name__)

TOKEN_REFRESH_SLACK_SECONDS = 30


class ServiceTokenProvider:

    def __init__(self, settings: Settings, http: httpx.AsyncClient):
        self.settings = settings
        self.http = http
        self._token: str | None = None
        self._expires_at = 0.0
        self._lock = asyncio.Lock()

    async def token(self) -> str:
        async with self._lock:
            if self._token and time.monotonic() < self._expires_at:
                return self._token
            response = await self.http.post(
                f"{self.settings.authentication_service_base_url}/api/v1/authentication/token",
                data={"grant_type": "client_credentials",
                      "client_id": self.settings.authentication_service_client_id,
                      "client_secret": self.settings.authentication_service_client_secret})
            response.raise_for_status()
            body = response.json()
            self._token = body["access_token"]
            self._expires_at = time.monotonic() + max(0, int(body.get("expires_in", 0)) - TOKEN_REFRESH_SLACK_SECONDS)
            return self._token

    def invalidate(self) -> None:
        self._token = None


class PlatformClient:

    def __init__(self, settings: Settings):
        self.settings = settings
        self.http = httpx.AsyncClient(timeout=httpx.Timeout(30.0))
        self.tokens = ServiceTokenProvider(settings, self.http)

    async def close(self):
        await self.http.aclose()

    async def _request(self, method: str, url: str, **kwargs):
        for attempt in range(2):
            headers = {"Authorization": f"Bearer {await self.tokens.token()}"}
            response = await self.http.request(method, url, headers=headers, **kwargs)
            if response.status_code == 401 and attempt == 0:
                self.tokens.invalidate()
                continue
            response.raise_for_status()
            return response.json().get("data") if response.content else None
        return None

    async def collection_plan(self, topic_ids: list[str] | None) -> list[tuple[Topic, list[Source]]]:
        params = [("topicIds", t) for t in topic_ids] if topic_ids else None
        data = await self._request("GET", f"{self.settings.topic_service_base_url}/api/v1/collection-plan",
                                   params=params)
        return [(Topic.from_api(item["topic"]), [Source.from_api(s) for s in item["sources"]]) for item in data or []]

    async def subscribed_topic_ids(self) -> set[str]:
        data = await self._request("GET", f"{self.settings.subscription_service_base_url}/api/v1/subscribed-topics")
        return {row["topicId"] for row in data or []}

    async def start_run(self, trigger: str, topics_planned: int) -> str:
        data = await self._request("POST", f"{self.settings.content_service_base_url}/api/v1/pipeline-runs",
                                   json={"trigger": trigger, "topicsPlanned": topics_planned})
        return data["id"]

    async def finish_run(self, run_id: str, status: str, items_collected: int, notes: str | None):
        await self._request("POST", f"{self.settings.content_service_base_url}/api/v1/pipeline-runs/{run_id}/finish",
                            json={"status": status, "itemsCollected": items_collected, "notes": notes})

    async def report_error(self, run_id: str | None, stage: str, source: str | None, topic_id: str | None, message: str):
        try:
            await self._request("POST", f"{self.settings.content_service_base_url}/api/v1/pipeline-errors", json={
                "runId": run_id, "stage": stage, "source": source, "topicId": topic_id, "message": message[:4000]})
        except httpx.HTTPError as exc:
            log.warning("Could not record the pipeline error: %s", exc)

    async def profile_source(self, page: PageInfo) -> dict | None:
        candidates = [{"url": f.url, "title": f.title, "description": f.description, "language": f.language,
                       "itemTitles": f.item_titles[:8]} for f in page.feeds]
        return await self._request("POST", f"{self.settings.ai_service_base_url}/api/v1/source-profiles", json={
            "pageUrl": page.url, "pageTitle": page.title, "pageDescription": page.description,
            "candidates": candidates})

    async def suggest_topic(self, request: dict) -> dict | None:
        return await self._request("POST", f"{self.settings.ai_service_base_url}/api/v1/topic-suggestions",
                                   json=request, timeout=httpx.Timeout(90.0))

    async def guess_feeds(self, page: PageInfo) -> list[str]:
        data = await self._request("POST", f"{self.settings.ai_service_base_url}/api/v1/feed-guesses",
                                   json={"pageUrl": page.url, "pageTitle": page.title})
        return list((data or {}).get("urls") or [])

    async def known_urls(self, urls: list[str]) -> set[str]:
        if not urls:
            return set()
        data = await self._request("POST", f"{self.settings.content_service_base_url}/api/v1/contents/known-urls",
                                   json={"urls": urls})
        return set(data or [])


# content-api keeps at most 40k characters of an article; a larger text only risks the Kafka message limit.
MAX_EVENT_TEXT_CHARS = 60_000


def to_event(run_id: str, topic: Topic, source: Source, doc: Document) -> dict:
    def iso(value: datetime | None):
        return value.isoformat() if value else None

    return {
        "runId": run_id, "topicId": topic.id, "topicName": topic.name, "topicDescription": topic.description,
        "topicKeywords": topic.keywords, "minimumRelevance": topic.min_relevance,
        "sourceId": source.id, "sourceName": doc.source_name or source.name,
        "url": doc.url, "title": doc.title[:1_000], "text": (doc.text or "")[:MAX_EVENT_TEXT_CHARS],
        "imageUrl": doc.image_url,
        "author": doc.author, "publishedAt": iso(doc.published_at), "language": doc.language,
    }


class EventPublisher:

    def __init__(self, settings: Settings):
        self.settings = settings
        self.producer: AIOKafkaProducer | None = None
        self._starting = asyncio.Lock()

    async def start(self):
        security = {}
        if self.settings.kafka_security_protocol != "PLAINTEXT":
            security["security_protocol"] = self.settings.kafka_security_protocol
            if self.settings.kafka_security_protocol in ("SSL", "SASL_SSL"):
                from aiokafka.helpers import create_ssl_context

                security["ssl_context"] = create_ssl_context()
            if self.settings.kafka_sasl_mechanism:
                security.update(sasl_mechanism=self.settings.kafka_sasl_mechanism,
                                sasl_plain_username=self.settings.kafka_sasl_username,
                                sasl_plain_password=self.settings.kafka_sasl_password)
        producer = AIOKafkaProducer(bootstrap_servers=self.settings.kafka_bootstrap_servers,
                                    acks="all", enable_idempotence=True, **security)
        try:
            await producer.start()
        except BaseException:
            await producer.stop()
            raise
        # Only a started producer is kept: a failed one is replaced on the next publication.
        self.producer = producer

    async def publish(self, event: dict, correlation_id: str | None = None):
        async with self._starting:
            if self.producer is None:
                await self.start()
        headers = [("X-Request-Id", correlation_id.encode())] if correlation_id else None
        await self.producer.send_and_wait(self.settings.content_collected_topic,
                                          value=json.dumps(event, ensure_ascii=False).encode("utf-8"),
                                          key=str(event["topicId"]).encode(), headers=headers)

    async def close(self):
        if self.producer is not None:
            await self.producer.stop()
