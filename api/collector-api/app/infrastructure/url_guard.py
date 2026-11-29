"""Keeps outgoing requests on the public internet (SSRF protection).

The URLs this service downloads come from feeds, aggregators and page links, i.e. from third
parties. Without this guard a crafted link, or a redirect, could make the service call internal services or
the cloud metadata endpoint and feed their answers into a summary.
"""
import asyncio
import ipaddress
import socket

import httpx

ALLOWED_SCHEMES = ("http", "https")
ALLOWED_PORTS = (None, 80, 443)


class BlockedUrl(Exception):
    pass


def _is_public(address: str) -> bool:
    ip = ipaddress.ip_address(address.split("%")[0])
    if isinstance(ip, ipaddress.IPv6Address) and ip.ipv4_mapped is not None:
        ip = ip.ipv4_mapped
    return ip.is_global and not ip.is_multicast


async def _resolve(host: str, port: int) -> set[str]:
    infos = await asyncio.get_running_loop().getaddrinfo(host, port, type=socket.SOCK_STREAM)
    return {info[4][0] for info in infos}


async def ensure_public(url: httpx.URL | str) -> None:
    url = httpx.URL(str(url))
    if url.scheme not in ALLOWED_SCHEMES or not url.host:
        raise BlockedUrl(f"Only http(s) URLs are allowed: {url}")
    if url.port not in ALLOWED_PORTS:
        raise BlockedUrl(f"Only the standard web ports are allowed: {url}")
    try:
        ipaddress.ip_address(url.host)
        addresses = {url.host}
    except ValueError:
        try:
            addresses = await _resolve(url.host, url.port or 443)
        except socket.gaierror as exc:
            raise BlockedUrl(f"Unknown host: {url.host}") from exc
    if not addresses or not all(_is_public(a) for a in addresses):
        raise BlockedUrl(f"The host is not on the public internet: {url.host}")


async def _check_request(request: httpx.Request) -> None:
    await ensure_public(request.url)


def public_client(**kwargs) -> httpx.AsyncClient:
    """An AsyncClient that validates every request it sends, redirects included."""
    hooks = kwargs.pop("event_hooks", {}) or {}
    hooks = {**hooks, "request": [_check_request, *hooks.get("request", [])]}
    return httpx.AsyncClient(event_hooks=hooks, **kwargs)


class ResponseTooLarge(Exception):
    pass


async def get_limited(client: httpx.AsyncClient, url: str, max_bytes: int, truncate: bool = False,
                      **kwargs) -> tuple[httpx.Response, bytes]:
    """GET that stops reading after max_bytes, so a huge or endless body cannot exhaust the memory.

    With truncate the first max_bytes are returned (enough for the head of an HTML page); otherwise a larger
    body is an error (a cut feed or JSON document would be useless).
    """
    async with client.stream("GET", url, **kwargs) as response:
        body = bytearray()
        async for chunk in response.aiter_bytes():
            body.extend(chunk)
            if len(body) > max_bytes:
                if truncate:
                    return response, bytes(body[:max_bytes])
                raise ResponseTooLarge(f"More than {max_bytes} bytes from {str(response.url)[:200]}")
        return response, bytes(body)
