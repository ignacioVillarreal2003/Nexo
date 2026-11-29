import logging
import secrets
from dataclasses import dataclass
from functools import lru_cache

import jwt
from fastapi import Depends, Header, HTTPException
from fastapi.security import HTTPBasic, HTTPBasicCredentials

from .config import Settings, get_settings

log = logging.getLogger(__name__)

_basic = HTTPBasic(auto_error=False)


@dataclass(frozen=True)
class Principal:
    subject: str
    service: bool
    authorities: frozenset[str]


@lru_cache
def _jwks_client(url: str) -> jwt.PyJWKClient:
    return jwt.PyJWKClient(url, cache_keys=True, lifespan=600, timeout=5)


def decode(token: str, settings: Settings) -> Principal:
    try:
        signing_key = _jwks_client(settings.jwks_url).get_signing_key_from_jwt(token)
    except jwt.PyJWKClientConnectionError as exc:
        log.error("Could not fetch the signing keys from %s: %s", settings.jwks_url, exc)
        raise HTTPException(status_code=503, detail="Token verification is temporarily unavailable") from exc
    except jwt.PyJWTError as exc:
        log.debug("Rejected token: %s", exc)
        raise HTTPException(status_code=401, detail="Invalid or expired token") from exc
    try:
        claims = jwt.decode(token, signing_key.key, algorithms=["RS256"], issuer=settings.jwt_issuer,
                            options={"require": ["exp", "iat", "sub"]})
    except jwt.PyJWTError as exc:
        log.debug("Rejected token: %s", exc)
        raise HTTPException(status_code=401, detail="Invalid or expired token") from exc
    service = claims.get("type") == "service"
    values = claims.get("scopes" if service else "permissions") or []
    return Principal(subject=str(claims["sub"]), service=service, authorities=frozenset(map(str, values)))


def principal(authorization: str | None = Header(default=None),
              settings: Settings = Depends(get_settings)) -> Principal:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="Missing bearer token")
    return decode(authorization[7:], settings)


def require_any_authority(*authorities: str):
    def check(user: Principal = Depends(principal)) -> Principal:
        if not user.authorities.intersection(authorities):
            raise HTTPException(status_code=403, detail=f"Requires one of {', '.join(authorities)}")
        return user
    return check


def require_authority(authority: str):
    def check(user: Principal = Depends(principal)) -> Principal:
        if authority not in user.authorities:
            raise HTTPException(status_code=403, detail=f"Requires {authority}")
        return user
    return check


def require_monitoring(credentials: HTTPBasicCredentials | None = Depends(_basic),
                       settings: Settings = Depends(get_settings)) -> None:
    """HTTP Basic for /metrics, the same credentials the Java services use for Prometheus."""
    if not settings.monitoring_password:
        raise HTTPException(status_code=404, detail="Not found")
    valid = credentials is not None and secrets.compare_digest(
        credentials.username.encode(), settings.monitoring_username.encode()) and secrets.compare_digest(
        credentials.password.encode(), settings.monitoring_password.encode())
    if not valid:
        raise HTTPException(status_code=401, detail="Monitoring credentials required",
                            headers={"WWW-Authenticate": "Basic"})
