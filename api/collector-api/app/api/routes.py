import asyncio
from typing import Annotated, Literal

from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel, Field, StringConstraints

from ..core import web
from ..core.config import get_settings
from ..core.security import Principal, require_any_authority, require_authority
from ..infrastructure.discovery import DiscoveryError
from ..services.collector import Collector
from ..services.source_discovery import SourceDiscovery
from ..services.topic_advisor import AdvisorUnavailable, TopicAdvisor

router = APIRouter()
trigger_permission = require_any_authority(get_settings().manage_authority, get_settings().request_authority)
read_permission = require_authority(get_settings().read_authority)
source_permission = require_authority(get_settings().source_authority)


class CollectionRequest(BaseModel):
    topicIds: list[Annotated[str, StringConstraints(max_length=64)]] | None = Field(default=None, max_length=500)


class SourceDiscoveryRequest(BaseModel):
    url: str = Field(min_length=3, max_length=1000)


def collector_of(request: Request) -> Collector:
    return request.app.state.collector


Short = Annotated[str, StringConstraints(max_length=300)]


class CatalogOption(BaseModel):
    id: Short
    name: Short


class SourceOption(BaseModel):
    id: Short
    name: Short
    type: Short
    url: Annotated[str, StringConstraints(max_length=2_048)] | None = None
    language: Annotated[str, StringConstraints(max_length=20)] | None = None


class TopicSuggestionBody(BaseModel):
    name: str = Field(min_length=2, max_length=120)
    idea: str | None = Field(default=None, max_length=500)
    description: Annotated[str, StringConstraints(max_length=2_000)] | None = None
    keywords: list[Short] = Field(default_factory=list, max_length=30)
    scope: Literal["ALL", "GENERAL", "DETAILS", "SOURCES"] = "ALL"
    categories: list[CatalogOption] = Field(default_factory=list, max_length=100)
    sources: list[SourceOption] = Field(default_factory=list, max_length=300)
    selectedSourceIds: list[Short] = Field(default_factory=list, max_length=300)


def advisor_of(request: Request) -> TopicAdvisor:
    return request.app.state.advisor


def discovery_of(request: Request) -> SourceDiscovery:
    return request.app.state.discovery


@router.get("/actuator/health")
def health():
    return {"status": "UP"}


@router.get("/actuator/health/liveness")
def liveness():
    return {"status": "UP"}


@router.post("/api/v1/collections", status_code=202)
async def trigger(request: Request, body: CollectionRequest | None = None,
                  collector: Collector = Depends(collector_of), caller: Principal = Depends(trigger_permission)):
    settings = get_settings()
    topic_ids = body.topicIds if body else None
    if settings.manage_authority not in caller.authorities:
        if not topic_ids:
            raise HTTPException(status_code=403, detail="On-demand collections must name their topics")
        if len(topic_ids) > settings.max_requested_topics:
            raise HTTPException(status_code=400, detail=f"At most {settings.max_requested_topics} topics per request")
    # A task just created has not taken the collector's lock yet, but it will.
    if collector.running or any(not task.done() for task in request.app.state.tasks):
        raise HTTPException(status_code=409, detail="A collection is already running")
    task = asyncio.create_task(collector.run("MANUAL", topic_ids))
    request.app.state.tasks.add(task)
    task.add_done_callback(request.app.state.tasks.discard)
    return web.ok(None, "Collection started", request.state.request_id)


@router.get("/api/v1/collections/current", dependencies=[Depends(read_permission)])
def current(request: Request, collector: Collector = Depends(collector_of)):
    s = collector.state
    return web.ok({
        "running": collector.running, "runId": s.run_id, "trigger": s.trigger, "status": s.status,
        "startedAt": s.started_at.isoformat() if s.started_at else None,
        "finishedAt": s.finished_at.isoformat() if s.finished_at else None,
        "topicsPlanned": s.topics_planned, "topicsDone": s.topics_done,
        "itemsPublished": s.items_published, "sourceErrors": s.source_errors,
    }, request_id=request.state.request_id)


@router.post("/api/v1/source-suggestions", dependencies=[Depends(source_permission)])
async def suggest_source(body: SourceDiscoveryRequest, request: Request,
                         discovery: SourceDiscovery = Depends(discovery_of)):
    try:
        suggestion = await discovery.suggest(body.url)
    except DiscoveryError as exc:
        return web.error(request, 422, "SOURCE_NOT_DETECTED", str(exc))
    return web.ok(suggestion, request_id=request.state.request_id)


@router.post("/api/v1/topic-suggestions", dependencies=[Depends(source_permission)])
async def suggest_topic(body: TopicSuggestionBody, request: Request, advisor: TopicAdvisor = Depends(advisor_of)):
    try:
        suggestion = await advisor.suggest(body.model_dump())
    except AdvisorUnavailable as exc:
        return web.error(request, 503, "SERVICE_UNAVAILABLE", str(exc))
    return web.ok(suggestion, request_id=request.state.request_id)
