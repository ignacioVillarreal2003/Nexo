import asyncio
import html
import json
import logging
import re
import urllib.parse

import httpx

from .url_guard import BlockedUrl, get_limited

log = logging.getLogger(__name__)

MAX_PAGE_BYTES = 3 * 1024 * 1024

_TAG = re.compile(r"<[^>]+>")
_IMG = re.compile(r"<img[^>]+src=[\"']([^\"']+)[\"']", re.I)
_WS = re.compile(r"\s+")


def strip_html(value: str | None) -> str:
    if not value:
        return ""
    text = _TAG.sub(" ", value)
    return _WS.sub(" ", html.unescape(text)).strip()


def first_image(value: str | None) -> str | None:
    if not value:
        return None
    m = _IMG.search(value)
    return m.group(1) if m and m.group(1).startswith("http") else None


def _extract(page: str) -> tuple[str, str | None]:
    import trafilatura

    try:
        text = trafilatura.extract(page, include_comments=False, include_tables=False, favor_precision=True) or ""
    except Exception as exc:
        log.debug("Could not extract the article text: %s", exc)
        return "", None
    image = None
    try:
        meta = trafilatura.extract_metadata(page)
        image = getattr(meta, "image", None) if meta else None
    except Exception:
        pass
    return text.strip(), image if image and image.startswith(("http://", "https://")) else None


async def extract_article(client: httpx.AsyncClient, url: str) -> tuple[str, str | None]:
    """Downloads an article (public internet only, at most MAX_PAGE_BYTES) and extracts its text off the loop."""
    try:
        response, body = await get_limited(client, url, MAX_PAGE_BYTES, truncate=True, follow_redirects=True)
    except BlockedUrl as exc:
        log.warning("Refused to download %s: %s", url[:120], exc)
        return "", None
    except httpx.HTTPError as exc:
        log.debug("No se pudo descargar %s: %s", url, exc)
        return "", None
    if response.status_code >= 400 or "html" not in response.headers.get("content-type", "html"):
        return "", None
    page = body.decode(response.encoding or "utf-8", errors="replace")
    return await asyncio.to_thread(_extract, page)


_GN_SIGNATURE = re.compile(r'data-n-a-sg="([^"]+)"')
_GN_TIMESTAMP = re.compile(r'data-n-a-ts="([^"]+)"')
_GN_BATCH_URL = "https://news.google.com/_/DotsSplashUi/data/batchexecute"


def is_google_news(url: str) -> bool:
    parsed = urllib.parse.urlparse(url)
    return parsed.netloc == "news.google.com" and "/articles/" in parsed.path


async def resolve_google_news(client: httpx.AsyncClient, url: str) -> str | None:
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
    except (httpx.HTTPError, BlockedUrl, IndexError, KeyError, TypeError, ValueError) as exc:
        log.debug("No se pudo resolver %s: %s", url[:120], exc)
        return None
    return resolved if isinstance(resolved, str) and resolved.startswith("http") else None
