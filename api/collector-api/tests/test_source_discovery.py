import asyncio

import httpx
import pytest

from app.core.config import Settings
from app.infrastructure import discovery, url_guard  # noqa: F401
from app.infrastructure.discovery import DiscoveryError, discover_feeds, ensure_public_url
from app.services.source_discovery import SourceDiscovery, known_service

FEED = b"""<?xml version="1.0"?><rss version="2.0"><channel><title>Diario Ejemplo - Portada</title>
<language>es-AR</language><item><title>Primera nota</title><link>https://diario.example/1</link></item>
<item><title>Segunda nota</title><link>https://diario.example/2</link></item></channel></rss>"""

PAGE = b"""<html><head><title>Diario Ejemplo | Noticias</title>
<meta property="og:site_name" content="Diario Ejemplo">
<link rel="alternate" type="application/rss+xml" href="/rss/portada.xml"></head><body>Hola</body></html>"""


@pytest.fixture(autouse=True)
def public_dns(monkeypatch):
    async def resolve(host, port):
        return {"127.0.0.1" if host in ("localhost", "intranet.local") else "93.184.216.34"}
    monkeypatch.setattr(url_guard, "_resolve", resolve)


def client(routes: dict[str, tuple[int, bytes]]) -> httpx.AsyncClient:
    def handle(request: httpx.Request) -> httpx.Response:
        status, body = routes.get(str(request.url), (404, b""))
        return httpx.Response(status, content=body)
    return httpx.AsyncClient(transport=httpx.MockTransport(handle))


def test_finds_the_feed_linked_from_the_page():
    http = client({"https://diario.example/": (200, PAGE), "https://diario.example/rss/portada.xml": (200, FEED)})
    page = asyncio.run(discover_feeds(http, "https://diario.example/"))
    assert page.title == "Diario Ejemplo"
    assert [f.url for f in page.feeds] == ["https://diario.example/rss/portada.xml"]
    assert page.feeds[0].language == "es-AR"
    assert page.feeds[0].item_titles == ["Primera nota", "Segunda nota"]


def test_a_feed_url_is_accepted_directly():
    http = client({"https://diario.example/rss.xml": (200, FEED)})
    page = asyncio.run(discover_feeds(http, "https://diario.example/rss.xml"))
    assert page.feeds[0].title == "Diario Ejemplo - Portada"


def test_private_addresses_are_rejected():
    with pytest.raises(DiscoveryError):
        asyncio.run(ensure_public_url("http://localhost:8090/admin"))
    with pytest.raises(DiscoveryError):
        asyncio.run(ensure_public_url("ftp://diario.example/"))


def test_known_services_get_their_own_type():
    assert known_service("https://arxiv.org/list/cs.AI/recent").type == "ARXIV"
    assert known_service("https://news.ycombinator.com/").minPoints == 20
    assert known_service("https://diario.example/") is None


class FakePlatform:
    def __init__(self, profile=None, fail=False):
        self.profile, self.fail = profile, fail

    async def profile_source(self, page):
        if self.fail:
            raise httpx.ConnectError("ai down")
        return self.profile


def suggest(platform, monkeypatch):
    async def fake_discover(http, url):
        return discovery.PageInfo(url=url, title="Diario Ejemplo", feeds=[
            discovery.FeedInfo(url="https://diario.example/rss/deportes.xml", title="Deportes", language="es"),
            discovery.FeedInfo(url="https://diario.example/rss/portada.xml", title="Portada", language="es")])
    monkeypatch.setattr("app.services.source_discovery.discover_feeds", fake_discover)
    return asyncio.run(SourceDiscovery(Settings(), platform).suggest("diario.example"))


def test_suggestion_uses_the_feed_the_ai_picked(monkeypatch):
    result = suggest(FakePlatform({"chosenIndex": 1, "name": "Diario Ejemplo", "language": "es", "mode": "GEMINI"}),
                     monkeypatch)
    assert result == {"name": "Diario Ejemplo", "type": "RSS", "url": "https://diario.example/rss/portada.xml",
                      "maxItems": 20, "language": "es", "minPoints": None, "mode": "GEMINI"}


def test_suggestion_still_works_when_the_ai_is_down(monkeypatch):
    result = suggest(FakePlatform(fail=True), monkeypatch)
    assert (result["url"], result["name"], result["mode"]) == ("https://diario.example/rss/deportes.xml",
                                                              "Diario Ejemplo", "HEURISTIC")


def test_rss_links_in_the_page_body_are_followed():
    page = b"""<html><head><title>Otro Diario</title></head><body>
    <a href="https://feeds.otro.example/portada.xml">RSS</a><a href="/contacto">Contacto</a></body></html>"""
    http = client({"https://otro.example/": (200, page), "https://feeds.otro.example/portada.xml": (200, FEED)})
    result = asyncio.run(discover_feeds(http, "https://otro.example/"))
    assert [f.url for f in result.feeds] == ["https://feeds.otro.example/portada.xml"]


def test_the_ai_guess_is_used_only_when_it_is_a_real_feed(monkeypatch):
    async def no_feeds(http, url):
        return discovery.PageInfo(url=url, title="Diario Ejemplo", feeds=[])

    async def validate(http, urls, limit=6):
        return [discovery.FeedInfo(url=u, title="Diario Ejemplo") for u in urls if u.endswith("real.xml")]

    class GuessingPlatform(FakePlatform):
        async def guess_feeds(self, page):
            return ["https://diario.example/inventado.xml", "https://feeds.diario.example/real.xml"]

    monkeypatch.setattr("app.services.source_discovery.discover_feeds", no_feeds)
    monkeypatch.setattr("app.services.source_discovery.validate_feeds", validate)
    result = asyncio.run(SourceDiscovery(Settings(), GuessingPlatform(fail=True)).suggest("diario.example"))
    assert result["url"] == "https://feeds.diario.example/real.xml"


def test_topic_advisor_keeps_only_new_outlets_with_a_real_feed(monkeypatch):
    from app.services.topic_advisor import TopicAdvisor

    class AdvisingPlatform:
        async def suggest_topic(self, request):
            return {"description": "d", "keywords": ["k"], "existingSourceIds": ["s1"], "newSources": [
                {"name": "Diario Ejemplo", "pageUrl": "https://diario.example/"},
                {"name": "Sin Feed", "pageUrl": "https://sinfeed.example/"},
                {"name": "Ya Existe", "pageUrl": "https://www.existente.example/"}]}

    async def fake_discover(http, url):
        feeds = [discovery.FeedInfo(url="https://diario.example/rss.xml", language="es")] if "diario" in url else []
        return discovery.PageInfo(url=url, feeds=feeds)

    monkeypatch.setattr("app.services.topic_advisor.discover_feeds", fake_discover)
    request = {"name": "Tema", "sources": [{"id": "s1", "name": "Existente", "type": "RSS",
                                            "url": "https://existente.example/rss"}]}
    result = asyncio.run(TopicAdvisor(Settings(), AdvisingPlatform()).suggest(request))
    assert [(s["name"], s["url"], s["language"]) for s in result["newSources"]] == [
        ("Diario Ejemplo", "https://diario.example/rss.xml", "es")]


def test_topic_advisor_reports_when_the_ai_is_down():
    from app.services.topic_advisor import AdvisorUnavailable, TopicAdvisor

    class DownPlatform:
        async def suggest_topic(self, request):
            raise httpx.ConnectError("down")

    with pytest.raises(AdvisorUnavailable):
        asyncio.run(TopicAdvisor(Settings(), DownPlatform()).suggest({"name": "Tema"}))
