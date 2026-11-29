import asyncio
import logging
from contextlib import asynccontextmanager

from fastapi import Depends, FastAPI
from prometheus_fastapi_instrumentator import Instrumentator

from .api.routes import router
from .core import web
from .core.config import Settings, get_settings
from .core.security import require_monitoring
from .infrastructure.embeddings import SentenceTransformerEmbedder
from .services.processor import ContentProcessor

settings = get_settings()
web.configure_logging(settings.log_json)
log = logging.getLogger("ai")


def build_processor(settings: Settings) -> ContentProcessor:
    embedder = SentenceTransformerEmbedder(settings.embedding_model, settings.embedding_dim,
                                           settings.embedding_model_revision)
    llm = None
    if settings.llm_enabled:
        from .infrastructure.gemini import GeminiClient

        llm = GeminiClient(settings)
        log.info("Gemini enabled (%s)", settings.gemini_model)
    else:
        log.warning("GEMINI_API_KEY is empty: running in heuristic mode")
    return ContentProcessor(settings, embedder, llm)


@asynccontextmanager
async def lifespan(app: FastAPI):
    if not hasattr(app.state, "processor"):
        app.state.processor = build_processor(get_settings())
        warm_up = getattr(app.state.processor.embedder, "warm_up", None)
        if warm_up:
            asyncio.get_running_loop().run_in_executor(None, warm_up)
    yield


docs = settings.docs_enabled
app = FastAPI(title="Nexo AI API", version="1.0.0", lifespan=lifespan,
              description="Analysis, comparison, full briefs and embeddings of collected content.",
              docs_url="/docs" if docs else None, redoc_url="/redoc" if docs else None,
              openapi_url="/openapi.json" if docs else None)
Instrumentator().instrument(app).expose(app, include_in_schema=False, dependencies=[Depends(require_monitoring)])
web.install(app, settings.max_request_bytes)
app.include_router(router)
