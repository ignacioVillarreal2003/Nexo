import asyncio
import urllib.parse
from dataclasses import dataclass, field
from html.parser import HTMLParser

import feedparser
import httpx

from .url_guard import BlockedUrl, ensure_public, get_limited

FEED_MIME_TYPES = {"application/rss+xml", "application/atom+xml", "application/feed+json", "application/xml",
                   "text/xml"}
COMMON_FEED_PATHS = ("/feed", "/rss", "/rss.xml", "/feed.xml", "/atom.xml", "/index.xml")
MAX_PAGE_BYTES = 2_000_000


class DiscoveryError(Exception):
    pass


@dataclass
class FeedInfo:
    url: str
    title: str | None = None
    description: str | None = None
    language: str | None = None
    item_titles: list[str] = field(default_factory=list)


@dataclass
class PageInfo:
    url: str
    title: str | None = None
    description: str | None = None
    feeds: list[FeedInfo] = field(default_factory=list)


class _PageParser(HTMLParser):

    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.feed_links: list[str] = []
        self.anchor_links: list[str] = []
        self._anchor_href: str | None = None
        self.title = ""
        self.description: str | None = None
        self.site_name: str | None = None
        self._in_title = False

    def handle_starttag(self, tag, attrs):
        a = {k.lower(): (v or "") for k, v in attrs}
        if tag == "link" and "alternate" in a.get("rel", "").lower() and a.get("type", "").lower() in FEED_MIME_TYPES:
            if a.get("href"):
                self.feed_links.append(a["href"])
        elif tag == "meta":
            key = (a.get("property") or a.get("name") or "").lower()
            if key in ("og:site_name", "application-name") and a.get("content"):
                self.site_name = self.site_name or a["content"].strip()
            elif key in ("description", "og:description") and a.get("content"):
                self.description = self.description or a["content"].strip()[:300]
        elif tag == "title":
            self._in_title = True
        elif tag == "a" and a.get("href"):
            href = a["href"]
            if any(word in href.lower() for word in ("rss", "/feed", "atom")):
                self.anchor_links.append(href)
            else:
                self._anchor_href = href

    def handle_endtag(self, tag):
        if tag == "title":
            self._in_title = False
        elif tag == "a":
            self._anchor_href = None

    def handle_data(self, data):
        if self._in_title:
            self.title += data
        elif self._anchor_href and data.strip().upper() in ("RSS", "FEED", "FEEDS", "RSS FEEDS"):
            self.anchor_links.append(self._anchor_href)
            self._anchor_href = None


async def ensure_public_url(url: str) -> str:
    """Friendly validation of an address typed by an administrator; every request is checked again on its way
    out (redirects included) by the public client."""
    parsed = urllib.parse.urlparse(url.strip())
    if parsed.scheme not in ("http", "https") or not parsed.hostname:
        raise DiscoveryError("La dirección tiene que empezar con http:// o https://")
    try:
        await ensure_public(parsed.geturl())
    except BlockedUrl as exc:
        if "Unknown host" in str(exc):
            raise DiscoveryError("No encontramos ese sitio") from exc
        raise DiscoveryError("Solo se pueden usar sitios públicos de internet") from exc
    return parsed.geturl()


def read_feed(url: str, content: bytes) -> FeedInfo | None:
    parsed = feedparser.parse(content)
    if not parsed.entries:
        return None
    meta = parsed.feed
    titles = [e.get("title", "").strip() for e in parsed.entries[:8] if e.get("title")]
    return FeedInfo(url=url, title=(meta.get("title") or "").strip() or None,
                    description=(meta.get("subtitle") or meta.get("description") or "").strip()[:300] or None,
                    language=(meta.get("language") or "").strip() or None, item_titles=titles)


async def _fetch(http: httpx.AsyncClient, url: str) -> tuple[httpx.Response, bytes] | None:
    try:
        response, content = await get_limited(http, url, MAX_PAGE_BYTES, truncate=True, follow_redirects=True)
    except (httpx.HTTPError, BlockedUrl):
        return None
    return (response, content) if response.status_code < 400 else None


async def _try_feed(http: httpx.AsyncClient, url: str) -> FeedInfo | None:
    try:
        await ensure_public_url(url)
    except DiscoveryError:
        return None
    fetched = await _fetch(http, url)
    if fetched is None:
        return None
    response, content = fetched
    return read_feed(str(response.url), content)


async def discover_feeds(http: httpx.AsyncClient, url: str, max_candidates: int = 6) -> PageInfo:
    url = await ensure_public_url(url)
    fetched = await _fetch(http, url)
    if fetched is None:
        raise DiscoveryError("No pudimos abrir esa página")
    response, content = fetched
    final_url = str(response.url)

    itself = read_feed(final_url, content)
    if itself is not None:
        return PageInfo(url=final_url, title=itself.title, description=itself.description, feeds=[itself])

    parser = _PageParser()
    parser.feed(content.decode(response.encoding or "utf-8", errors="replace"))
    linked = [urllib.parse.urljoin(final_url, href) for href in parser.feed_links + parser.anchor_links[:10]]
    origin = f"{urllib.parse.urlparse(final_url).scheme}://{urllib.parse.urlparse(final_url).netloc}"
    guesses = [] if linked else [origin + path for path in COMMON_FEED_PATHS]
    candidates = list(dict.fromkeys(linked + guesses))[: max_candidates * 2]

    page_title = (parser.site_name or " ".join(parser.title.split()) or None)
    return PageInfo(url=final_url, title=page_title, description=parser.description,
                    feeds=await validate_feeds(http, candidates, max_candidates))


async def validate_feeds(http: httpx.AsyncClient, urls: list[str], limit: int = 6) -> list[FeedInfo]:
    feeds = [f for f in await asyncio.gather(*(_try_feed(http, u) for u in urls)) if f is not None]
    return list({f.url: f for f in feeds}.values())[:limit]
