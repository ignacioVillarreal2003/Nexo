from fastapi import APIRouter, Depends, Request
from fastapi.responses import JSONResponse

from ..core import web
from ..core.config import get_settings
from ..core.security import require_authority
from ..domain.schemas import (AnalyzeRequest, BriefRequest, CompareRequest, EmbedRequest, EmbedResponse,
                              FeedGuessRequest, SourceProfileRequest, TopicSuggestionRequest)
from ..services.processor import ContentProcessor

router = APIRouter()
analyze_permission = require_authority(get_settings().required_authority)


def processor(request: Request) -> ContentProcessor:
    return request.app.state.processor


@router.get("/actuator/health/liveness")
def liveness():
    return {"status": "UP"}


@router.get("/actuator/health")
def health(p: ContentProcessor = Depends(processor)):
    """Readiness: UP once the embeddings model answers. Without it nothing can be analysed."""
    if p.llm is None:
        llm = "heuristic"
    else:
        llm = "gemini-cooldown" if p.llm.cooling_down else "gemini"
    embedder = p.embedder
    if getattr(embedder, "failure", None):
        return JSONResponse(status_code=503, content={"status": "DOWN", "embeddings": "FAILED", "llm": llm})
    if not getattr(embedder, "ready", True):
        return JSONResponse(status_code=503, content={"status": "DOWN", "embeddings": "LOADING", "llm": llm})
    return {"status": "UP", "embeddings": "READY", "llm": llm}


@router.post("/api/v1/analyses", dependencies=[Depends(analyze_permission)])
async def analyze(req: AnalyzeRequest, request: Request, p: ContentProcessor = Depends(processor)):
    result = await p.analyze(req)
    return web.ok(result.model_dump(by_alias=True), request_id=request.state.request_id)


@router.post("/api/v1/comparisons", dependencies=[Depends(analyze_permission)])
async def compare(req: CompareRequest, request: Request, p: ContentProcessor = Depends(processor)):
    result = await p.compare(req)
    return web.ok(result.model_dump(by_alias=True, mode="json"), request_id=request.state.request_id)


@router.post("/api/v1/briefs", dependencies=[Depends(analyze_permission)])
async def brief(req: BriefRequest, request: Request, p: ContentProcessor = Depends(processor)):
    result = await p.brief(req)
    if result is None:
        return web.error(request, 503, "SERVICE_UNAVAILABLE", "No language model is available right now; retry later")
    return web.ok(result.model_dump(by_alias=True), request_id=request.state.request_id)


@router.post("/api/v1/embeddings", dependencies=[Depends(analyze_permission)])
async def embed(req: EmbedRequest, request: Request, p: ContentProcessor = Depends(processor)):
    vectors = await p.embed(req.texts)
    body = EmbedResponse(embeddings=vectors, dimension=len(vectors[0]))
    return web.ok(body.model_dump(by_alias=True), request_id=request.state.request_id)


@router.post("/api/v1/source-profiles", dependencies=[Depends(analyze_permission)])
async def profile_source(req: SourceProfileRequest, request: Request, p: ContentProcessor = Depends(processor)):
    result = await p.profile_source(req)
    return web.ok(result.model_dump(by_alias=True), request_id=request.state.request_id)


@router.post("/api/v1/feed-guesses", dependencies=[Depends(analyze_permission)])
async def guess_feeds(req: FeedGuessRequest, request: Request, p: ContentProcessor = Depends(processor)):
    result = await p.guess_feeds(req)
    return web.ok(result.model_dump(by_alias=True), request_id=request.state.request_id)


@router.post("/api/v1/topic-suggestions", dependencies=[Depends(analyze_permission)])
async def suggest_topic(req: TopicSuggestionRequest, request: Request, p: ContentProcessor = Depends(processor)):
    result = await p.suggest_topic(req)
    return web.ok(result.model_dump(by_alias=True), request_id=request.state.request_id)
