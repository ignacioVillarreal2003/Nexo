import asyncio
import json
import logging
import re
import urllib.parse
from dataclasses import dataclass

import httpx

from .url_guard import BlockedUrl, public_client

log = logging.getLogger(__name__)

USER_AGENT = "Mozilla/5.0 (compatible; NexoReader/1.0; +https://nexo.local)"

_GN_SIGNATURE = re.compile(r'data-n-a-sg="([^"]+)"')
_GN_TIMESTAMP = re.compile(r'data-n-a-ts="([^"]+)"')
_GN_BATCH_URL = "https://news.google.com/_/DotsSplashUi/data/batchexecute"


@dataclass
class Article:
    url: str
    text: str = ""
    image_url: str | None = None


def is_google_news(url: str) -> bool:
    parsed = urllib.parse.urlparse(url)
    return parsed.netloc == "news.google.com" and "/articles/" in parsed.path


def _safe(url: str | None) -> bool:
    return bool(url) and url.startswith(("http://", "https://"))


async def _resolve_google_news(client: httpx.AsyncClient, url: str) -> str | None:
    article_id = urllib.parse.urlparse(url).path.rstrip("/").split("/")[-1]
    try:
        page = (await client.get(f"https://news.google.com/rss/articles/{article_id}", follow_redirects=True)).text
        signature, timestamp = _GN_SIGNATURE.search(page), _GN_TIMESTAMP.search(page)
        if not signature or not timestamp:
            return None
        request = ["Fbv4je",
                   '["garturlreq",[["X","X",["X","X"],null,null,1,1,"US:en",null,1,null,null,null,null,null,0,1],'
                   f'"X","X",1,[1,1,1],1,1,null,0,0,null,0],"{article_id}",{timestamp.group(1)},"{signature.group(1)}"]']
        response = await client.post(_GN_BATCH_URL, data={"f.req": json.dumps([[request]])},
                                     headers={"Content-Type": "application/x-www-form-urlencoded;charset=UTF-8"})
        body = response.text.split("\n\n", 1)[1]
        resolved = json.loads(json.loads(body)[0][2])[1]
    except (httpx.HTTPError, IndexError, KeyError, TypeError, ValueError) as exc:
        log.debug("No se pudo resolver %s: %s", url[:120], exc)
        return None
    return resolved if isinstance(resolved, str) and _safe(resolved) else None


def _extract(page: str) -> tuple[str, str | None]:
    import trafilatura

    text = trafilatura.extract(page, include_comments=False, include_tables=False, favor_precision=True) or ""
    image = None
    try:
        meta = trafilatura.extract_metadata(page)
        image = getattr(meta, "image", None) if meta else None
    except Exception:
        pass
    return text.strip(), image if _safe(image) else None


MAX_PAGE_BYTES = 3 * 1024 * 1024


async def _download(client: httpx.AsyncClient, url: str) -> tuple[str, str | None]:
    """Downloads at most MAX_PAGE_BYTES of an HTML page; returns its final URL and text (None if not HTML)."""
    async with client.stream("GET", url) as response:
        final_url = str(response.url)
        if response.status_code >= 400 or "html" not in response.headers.get("content-type", "html"):
            return final_url, None
        body = bytearray()
        async for chunk in response.aiter_bytes():
            body.extend(chunk)
            if len(body) >= MAX_PAGE_BYTES:
                break
        return final_url, bytes(body[:MAX_PAGE_BYTES]).decode(response.encoding or "utf-8", errors="replace")


async def read_article(url: str, timeout_seconds: float = 15) -> Article:
    if not _safe(url):
        return Article(url=url)
    headers = {"User-Agent": USER_AGENT, "Accept-Language": "es,en;q=0.8"}
    try:
        async with public_client(timeout=timeout_seconds, headers=headers, follow_redirects=True,
                                 max_redirects=5) as client:
            if is_google_news(url):
                url = await _resolve_google_news(client, url) or url
                if is_google_news(url):
                    return Article(url=url)
            final_url, page = await _download(client, url)
            if page is None:
                return Article(url=final_url)
            text, image = await asyncio.to_thread(_extract, page)
            return Article(url=final_url, text=text, image_url=image)
    except BlockedUrl as exc:
        log.warning("Refused to read %s: %s", url[:120], exc)
        return Article(url=url)
    except httpx.HTTPError as exc:
        log.info("No se pudo leer la nota %s: %s", url[:120], exc)
        return Article(url=url)
