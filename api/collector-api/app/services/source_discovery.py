import logging
import urllib.parse
from dataclasses import asdict, dataclass

import httpx

from ..core.config import Settings
from ..infrastructure.url_guard import public_client
from ..infrastructure.discovery import DiscoveryError, PageInfo, discover_feeds, ensure_public_url, validate_feeds
from ..infrastructure.platform import PlatformClient

log = logging.getLogger(__name__)

DEFAULT_MAX_ITEMS = 20


@dataclass
class SourceSuggestion:
    name: str
    type: str
    url: str
    maxItems: int
    language: str | None
    minPoints: int | None
    mode: str


KNOWN_SERVICES: dict[str, SourceSuggestion] = {
    "arxiv.org": SourceSuggestion("arXiv", "ARXIV", "https://export.arxiv.org/api/query", 10, "en", None, "KNOWN"),
    "news.ycombinator.com": SourceSuggestion("Hacker News", "HACKERNEWS",
                                             "https://hn.algolia.com/api/v1/search_by_date", 15, "en", 20, "KNOWN"),
    "hn.algolia.com": SourceSuggestion("Hacker News", "HACKERNEWS", "https://hn.algolia.com/api/v1/search_by_date",
                                       15, "en", 20, "KNOWN"),
    "news.google.com": SourceSuggestion("Google News", "RSS_SEARCH",
                                        "https://news.google.com/rss/search?q={query}+when:2d&hl=es-419&gl=US&ceid=US:es-419",
                                        20, "es", None, "KNOWN"),
    "newsapi.org": SourceSuggestion("NewsAPI", "NEWSAPI", "https://newsapi.org/v2/everything", 20, "es", None, "KNOWN"),
}


def known_service(url: str) -> SourceSuggestion | None:
    host = (urllib.parse.urlparse(url).hostname or "").lower().removeprefix("www.")
    for domain, suggestion in KNOWN_SERVICES.items():
        if host == domain or host.endswith("." + domain):
            return suggestion
    return None


def fallback_name(page: PageInfo) -> str:
    title = (page.title or page.feeds[0].title or "").strip()
    if title:
        return title[:120]
    host = (urllib.parse.urlparse(page.url).hostname or "").removeprefix("www.")
    return host.split(".")[0].capitalize() or page.url


class SourceDiscovery:

    def __init__(self, settings: Settings, platform: PlatformClient):
        self.settings = settings
        self.platform = platform

    async def _guessed_feeds(self, page: PageInfo) -> list[str]:
        try:
            return await self.platform.guess_feeds(page)
        except httpx.HTTPError as exc:
            log.warning("The AI service could not guess feeds for %s: %s", page.url, exc)
            return []

    async def suggest(self, url: str) -> dict:
        url = url.strip()
        if "://" not in url:
            url = "https://" + url
        known = known_service(await ensure_public_url(url))
        if known is not None:
            return asdict(known)

        headers = {"User-Agent": self.settings.user_agent}
        async with public_client(timeout=self.settings.http_timeout_seconds, headers=headers) as http:
            page = await discover_feeds(http, url)
            if not page.feeds:
                page.feeds = await validate_feeds(http, await self._guessed_feeds(page))
        if not page.feeds:
            raise DiscoveryError("No encontramos un feed RSS en esa página. Probá con la portada del sitio "
                                 "o cargala de forma manual")

        index, name, language, mode = 0, fallback_name(page), page.feeds[0].language, "HEURISTIC"
        try:
            profile = await self.platform.profile_source(page)
            if profile:
                index = min(max(int(profile.get("chosenIndex", 0)), 0), len(page.feeds) - 1)
                name = (profile.get("name") or "").strip() or name
                language = profile.get("language") or page.feeds[index].language
                mode = profile.get("mode", mode)
        except httpx.HTTPError as exc:
            log.warning("The AI service could not profile %s: %s", url, exc)

        language = (language or "").strip().lower()[:2] or None
        return asdict(SourceSuggestion(name=name[:120], type="RSS", url=page.feeds[index].url,
                                       maxItems=DEFAULT_MAX_ITEMS, language=language, minPoints=None, mode=mode))
