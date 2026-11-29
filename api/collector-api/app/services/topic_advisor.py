import asyncio
import logging
import urllib.parse
from dataclasses import asdict

import httpx

from ..core.config import Settings
from ..infrastructure.url_guard import public_client
from ..infrastructure.discovery import DiscoveryError, discover_feeds, ensure_public_url
from ..infrastructure.platform import PlatformClient
from .source_discovery import DEFAULT_MAX_ITEMS, SourceSuggestion, known_service

log = logging.getLogger(__name__)

DISCOVERY_TIMEOUT_SECONDS = 25


class AdvisorUnavailable(Exception):
    pass


def _host(url: str | None) -> str:
    return (urllib.parse.urlparse(url or "").hostname or "").lower().removeprefix("www.")


class TopicAdvisor:

    def __init__(self, settings: Settings, platform: PlatformClient):
        self.settings = settings
        self.platform = platform

    async def suggest(self, request: dict) -> dict:
        try:
            suggestion = await self.platform.suggest_topic(request)
        except httpx.HTTPError as exc:
            log.warning("The AI service could not suggest the topic: %s", exc)
            raise AdvisorUnavailable("La IA no está disponible en este momento; probá de nuevo en un rato") from exc
        if not suggestion:
            raise AdvisorUnavailable("La IA no devolvió una sugerencia")

        known_hosts = {_host(s.get("url")) for s in request.get("sources", [])} - {""}
        ideas = [i for i in suggestion.get("newSources") or [] if _host(i.get("pageUrl")) not in known_hosts]
        suggestion["newSources"] = await self._verify(ideas)
        return suggestion

    async def _verify(self, ideas: list[dict]) -> list[dict]:
        if not ideas:
            return []
        headers = {"User-Agent": self.settings.user_agent}
        async with public_client(timeout=self.settings.http_timeout_seconds, headers=headers) as http:
            tasks = [self._verify_one(http, idea) for idea in ideas]
            try:
                results = await asyncio.wait_for(asyncio.gather(*tasks), DISCOVERY_TIMEOUT_SECONDS)
            except asyncio.TimeoutError:
                log.info("Verifying suggested sources took too long; none are proposed")
                return []
        unique: dict[str, dict] = {}
        for result in results:
            if result and result["url"] not in unique:
                unique[result["url"]] = result
        return list(unique.values())

    async def _verify_one(self, http: httpx.AsyncClient, idea: dict) -> dict | None:
        name, page_url = (idea.get("name") or "").strip(), (idea.get("pageUrl") or "").strip()
        try:
            known = known_service(await ensure_public_url(page_url))
            if known is not None:
                return {**asdict(known), "pageUrl": page_url}
            page = await discover_feeds(http, page_url)
        except (DiscoveryError, httpx.HTTPError) as exc:
            log.info("Suggested source %s was discarded: %s", page_url, exc)
            return None
        if not page.feeds:
            return None
        feed = page.feeds[0]
        language = (feed.language or "").strip().lower()[:2] or None
        return {**asdict(SourceSuggestion(name=name[:120] or page.title or _host(page_url), type="RSS", url=feed.url,
                                          maxItems=DEFAULT_MAX_ITEMS, language=language, minPoints=None,
                                          mode="GEMINI")), "pageUrl": page_url}
