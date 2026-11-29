import json
import logging
import re
import uuid
from datetime import datetime, timezone

from fastapi import FastAPI, Request
from fastapi.exceptions import HTTPException, RequestValidationError
from fastapi.responses import JSONResponse

from ..infrastructure.embeddings import EmbeddingsUnavailableError

log = logging.getLogger(__name__)

REQUEST_ID = "X-Request-Id"
_ACCEPTABLE_REQUEST_ID = re.compile(r"^[A-Za-z0-9._-]{1,100}$")
ERROR_CODES = {401: "UNAUTHORIZED", 403: "ACCESS_DENIED", 404: "RESOURCE_NOT_FOUND", 409: "CONFLICT",
               413: "PAYLOAD_TOO_LARGE", 503: "SERVICE_UNAVAILABLE"}


def ok(data, message: str | None = None, request_id: str | None = None) -> dict:
    return {
        "success": True,
        "data": data,
        "message": message,
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "requestId": request_id,
    }


def error(request: Request, status: int, code: str, message: str, headers: dict | None = None) -> JSONResponse:
    return JSONResponse(status_code=status, headers=headers, content={
        "timestamp": datetime.now(timezone.utc).isoformat(), "status": status, "code": code, "message": message,
        "path": request.url.path, "requestId": getattr(request.state, "request_id", None)})


class JsonFormatter(logging.Formatter):
    """One JSON object per line, for the log pipeline in production."""

    def format(self, record: logging.LogRecord) -> str:
        entry = {"timestamp": datetime.fromtimestamp(record.created, timezone.utc).isoformat(),
                 "level": record.levelname, "logger": record.name, "message": record.getMessage()}
        if record.exc_info:
            entry["exception"] = self.formatException(record.exc_info)
        return json.dumps(entry, ensure_ascii=False)


def configure_logging(json_logs: bool) -> None:
    handler = logging.StreamHandler()
    handler.setFormatter(JsonFormatter() if json_logs
                         else logging.Formatter("%(asctime)s %(levelname)s %(name)s - %(message)s"))
    logging.basicConfig(level=logging.INFO, handlers=[handler], force=True)


async def _too_large(request: Request, limit: int) -> bool:
    length = request.headers.get("content-length")
    if length is not None:
        return not length.isdigit() or int(length) > limit
    if request.method not in ("POST", "PUT", "PATCH"):
        return False
    body = bytearray()
    async for chunk in request.stream():
        body.extend(chunk)
        if len(body) > limit:
            return True
    request._body = bytes(body)  # replayed to the endpoint by Starlette
    return False


def install(app: FastAPI, max_request_bytes: int) -> None:
    @app.middleware("http")
    async def correlation_id(request: Request, call_next):
        incoming = request.headers.get(REQUEST_ID, "")
        request_id = incoming if _ACCEPTABLE_REQUEST_ID.match(incoming) else str(uuid.uuid4())
        request.state.request_id = request_id
        if await _too_large(request, max_request_bytes):
            response = error(request, 413, "PAYLOAD_TOO_LARGE", "The request body is too large")
        else:
            response = await call_next(request)
        response.headers[REQUEST_ID] = request_id
        return response

    @app.exception_handler(HTTPException)
    async def http_error(request: Request, exc: HTTPException):
        return error(request, exc.status_code, ERROR_CODES.get(exc.status_code, "BAD_REQUEST"), str(exc.detail),
                     headers=getattr(exc, "headers", None))

    @app.exception_handler(RequestValidationError)
    async def validation_error(request: Request, exc: RequestValidationError):
        return error(request, 400, "VALIDATION_FAILED", "The request is not valid")

    @app.exception_handler(EmbeddingsUnavailableError)
    async def embeddings_unavailable(request: Request, exc: EmbeddingsUnavailableError):
        log.error("The embeddings model is not available: %s", exc)
        return error(request, 503, "SERVICE_UNAVAILABLE", "The embeddings model is not available")

    @app.exception_handler(Exception)
    async def unexpected_error(request: Request, exc: Exception):
        log.exception("Unexpected error processing %s %s", request.method, request.url.path)
        return error(request, 500, "INTERNAL_ERROR", "An unexpected error occurred")
