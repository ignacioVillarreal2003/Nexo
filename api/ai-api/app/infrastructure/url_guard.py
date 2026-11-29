"""Keeps outgoing requests on the public internet (SSRF protection).

The URLs this service downloads come from collected news (RSS items, Google News links), i.e. from third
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
            infos = await asyncio.get_running_loop().getaddrinfo(url.host, url.port or 443,
                                                                 type=socket.SOCK_STREAM)
        except socket.gaierror as exc:
            raise BlockedUrl(f"Unknown host: {url.host}") from exc
        addresses = {info[4][0] for info in infos}
    if not addresses or not all(_is_public(a) for a in addresses):
        raise BlockedUrl(f"The host is not on the public internet: {url.host}")


async def _check_request(request: httpx.Request) -> None:
    await ensure_public(request.url)


def public_client(**kwargs) -> httpx.AsyncClient:
    """An AsyncClient that validates every request it sends, redirects included."""
    hooks = kwargs.pop("event_hooks", {}) or {}
    hooks = {**hooks, "request": [_check_request, *hooks.get("request", [])]}
    return httpx.AsyncClient(event_hooks=hooks, **kwargs)
