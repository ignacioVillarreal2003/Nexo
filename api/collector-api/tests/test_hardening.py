import asyncio

import httpx
import pytest
from fastapi.testclient import TestClient

from app.core.config import Settings, get_settings
from app.domain.models import Document
from app.infrastructure import extraction, sources, url_guard
from app.infrastructure.discovery import discover_feeds
from app.infrastructure.platform import MAX_EVENT_TEXT_CHARS, to_event
from app.infrastructure.url_guard import BlockedUrl, ResponseTooLarge, ensure_public, get_limited, public_client
from app.main import app
from tests.test_collector import TOPIC, source


@pytest.fixture(autouse=True)
def fake_dns(monkeypatch):
    async def resolve(host, port):
        return {"10.0.0.7" if host.startswith("intranet") else "93.184.216.34"}
    monkeypatch.setattr(url_guard, "_resolve", resolve)


def redirecting_to(target: str):
    def handler(request: httpx.Request) -> httpx.Response:
        if request.url.host == "diario.example":
            return httpx.Response(302, headers={"location": target})
        return httpx.Response(200, headers={"content-type": "text/html"},
                              text="<html><body><p>internal secret page</p></body></html>")
    return handler


# ---------------------------------------------------------------- SSRF

@pytest.mark.parametrize("url", [
    "http://127.0.0.1/", "http://169.254.169.254/latest/meta-data/", "http://intranet.corp/",
    "http://[::ffff:10.0.0.1]/", "http://93.184.216.34:8094/", "gopher://93.184.216.34/",
])
def test_internal_or_unusual_destinations_are_refused(url):
    with pytest.raises(BlockedUrl):
        asyncio.run(ensure_public(url))


def test_an_article_link_that_redirects_inside_is_not_downloaded():
    async def run():
        async with public_client(transport=httpx.MockTransport(redirecting_to("http://169.254.169.254/x")),
                                 follow_redirects=True) as http:
            return await extraction.extract_article(http, "https://diario.example/nota")

    assert asyncio.run(run()) == ("", None)


def test_a_feed_that_redirects_inside_is_a_source_error():
    from tests.test_collector import RSS

    def handler(request: httpx.Request) -> httpx.Response:
        if request.url.host == "diario.example":
            return httpx.Response(302, headers={"location": "http://intranet.corp/rss"})
        return httpx.Response(200, content=RSS)

    async def run():
        async with public_client(transport=httpx.MockTransport(handler), follow_redirects=True) as http:
            return await sources.fetch_rss(http, source(url="https://diario.example/rss"), TOPIC, Settings())

    with pytest.raises(sources.SourceError, match="no permitida"):
        asyncio.run(run())


def test_source_discovery_does_not_follow_a_redirect_inside():
    from app.infrastructure.discovery import DiscoveryError

    async def run():
        async with public_client(transport=httpx.MockTransport(redirecting_to("http://10.1.2.3/feed")),
                                 follow_redirects=True) as http:
            return await discover_feeds(http, "https://diario.example/")

    with pytest.raises(DiscoveryError):
        asyncio.run(run())


# ---------------------------------------------------------------- bounded downloads and messages

def big(request: httpx.Request) -> httpx.Response:
    return httpx.Response(200, headers={"content-type": "text/html"}, content=b"a" * 200_000)


def test_downloads_stop_at_their_limit():
    async def strict():
        async with public_client(transport=httpx.MockTransport(big)) as http:
            await get_limited(http, "https://diario.example/", 50_000)

    async def truncated():
        async with public_client(transport=httpx.MockTransport(big)) as http:
            return await get_limited(http, "https://diario.example/", 50_000, truncate=True)

    with pytest.raises(ResponseTooLarge):
        asyncio.run(strict())
    _, body = asyncio.run(truncated())
    assert len(body) == 50_000


def test_events_carry_a_bounded_text():
    doc = Document(url="https://diario.example/1", title="t" * 5_000, text="x" * (MAX_EVENT_TEXT_CHARS * 2))
    event = to_event("run", TOPIC, source(), doc)
    assert len(event["text"]) == MAX_EVENT_TEXT_CHARS and len(event["title"]) == 1_000


def test_the_newsapi_key_travels_in_a_header_not_in_the_url():
    seen = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["url"], seen["key"] = str(request.url), request.headers.get("x-api-key")
        return httpx.Response(200, json={"articles": []})

    async def run():
        async with public_client(transport=httpx.MockTransport(handler)) as http:
            return await sources.fetch_newsapi(http, source("NEWSAPI"), TOPIC, Settings(newsapi_key="k-123"))

    asyncio.run(run())
    assert "k-123" not in seen["url"] and seen["key"] == "k-123"


# ---------------------------------------------------------------- HTTP surface

@pytest.fixture
def http():
    client = TestClient(app)
    yield client
    app.dependency_overrides.clear()


def test_metrics_need_the_monitoring_credentials(http):
    app.dependency_overrides[get_settings] = lambda: Settings(monitoring_password="s3cret")
    assert http.get("/metrics").status_code == 401
    assert http.get("/metrics", auth=("prometheus", "s3cret")).status_code == 200


def test_the_api_documentation_is_off_by_default(http):
    assert http.get("/docs").status_code == 404
    assert http.get("/openapi.json").status_code == 404


def test_oversized_bodies_are_rejected(http):
    response = http.post("/api/v1/source-suggestions", content=b"x" * (Settings().max_request_bytes + 1),
                         headers={"content-type": "application/json"})
    assert response.status_code == 413


# ---------------------------------------------------------------- collection resilience

def test_a_failing_article_does_not_abort_the_collection(monkeypatch):
    from datetime import datetime, timezone

    from app.services import collector as collector_module
    from app.services.collector import Collector
    from tests.test_collector import FakePlatform, FakePublisher

    async def feed(client, src, topic, settings):
        now = datetime.now(timezone.utc)
        return [Document(url="https://example.com/a", title="A", published_at=now),
                Document(url="https://example.com/b", title="B", published_at=now)]

    async def broken_extraction(http, url):
        raise RuntimeError("parser crashed")

    monkeypatch.setitem(sources.FETCHERS, "RSS", feed)
    monkeypatch.setattr(collector_module, "extract_article", broken_extraction)
    platform, publisher = FakePlatform(), FakePublisher()
    platform.known_urls = lambda urls: asyncio.sleep(0, result=set())
    state = asyncio.run(Collector(Settings(), platform, publisher).run("MANUAL"))

    assert state.status == "COMPLETED"
    assert sorted(e["url"] for e in publisher.events) == ["https://example.com/a", "https://example.com/b"]


def test_a_cancelled_collection_is_recorded_as_failed(monkeypatch):
    from app.services.collector import Collector
    from tests.test_collector import FakePlatform, FakePublisher

    async def slow(client, src, topic, settings):
        await asyncio.sleep(30)
        return []

    monkeypatch.setitem(sources.FETCHERS, "RSS", slow)
    platform = FakePlatform()

    async def run_and_cancel():
        task = asyncio.create_task(Collector(Settings(), platform, FakePublisher()).run("SCHEDULED"))
        await asyncio.sleep(0.05)
        task.cancel()
        with pytest.raises(asyncio.CancelledError):
            await task

    asyncio.run(run_and_cancel())
    assert platform.finished[0] == "FAILED"
