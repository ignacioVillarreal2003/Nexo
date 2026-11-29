import asyncio
import logging
from contextlib import asynccontextmanager

from apscheduler.schedulers.asyncio import AsyncIOScheduler
from apscheduler.triggers.cron import CronTrigger
from fastapi import Depends, FastAPI
from fastapi.middleware.cors import CORSMiddleware
from prometheus_fastapi_instrumentator import Instrumentator

from .api.routes import router
from .core import web
from .core.config import get_settings
from .core.security import require_monitoring
from .infrastructure.platform import EventPublisher, PlatformClient
from .services.collector import Collector
from .services.source_discovery import SourceDiscovery
from .services.topic_advisor import TopicAdvisor

settings = get_settings()
web.configure_logging(settings.log_json)
# httpx logs every request URL at INFO: too noisy for a crawler and it would echo query strings.
logging.getLogger("httpx").setLevel(logging.WARNING)
log = logging.getLogger("collector")


@asynccontextmanager
async def lifespan(app: FastAPI):
    settings = get_settings()
    platform = PlatformClient(settings)
    publisher = EventPublisher(settings)
    collector = Collector(settings, platform, publisher)
    app.state.collector = collector
    app.state.discovery = SourceDiscovery(settings, platform)
    app.state.advisor = TopicAdvisor(settings, platform)
    app.state.tasks = set()

    scheduler = AsyncIOScheduler(timezone="UTC")
    if settings.collect_cron and settings.scheduler_enabled:
        async def scheduled():
            if not collector.running and all(t.done() for t in app.state.tasks):
                task = asyncio.current_task()
                app.state.tasks.add(task)
                try:
                    await collector.run("SCHEDULED")
                finally:
                    app.state.tasks.discard(task)

        scheduler.add_job(scheduled, CronTrigger.from_crontab(settings.collect_cron, timezone="UTC"),
                          id="collection", misfire_grace_time=15 * 60, coalesce=True, max_instances=1)
        scheduler.start()
        log.info("Collection scheduled: '%s' (UTC)", settings.collect_cron)
    yield
    if scheduler.running:
        scheduler.shutdown(wait=False)
    # A collection in progress is cancelled and recorded as interrupted instead of left RUNNING.
    running = [t for t in app.state.tasks if not t.done()]
    for task in running:
        task.cancel()
    if running:
        await asyncio.wait(running, timeout=15)
    await publisher.close()
    await platform.close()


docs = settings.docs_enabled
app = FastAPI(title="Nexo Collector API", version="1.0.0", lifespan=lifespan,
              description="Gathers content from the configured sources and publishes it for processing.",
              docs_url="/docs" if docs else None, redoc_url="/redoc" if docs else None,
              openapi_url="/openapi.json" if docs else None)
app.add_middleware(
    CORSMiddleware,
    allow_origins=[o.strip() for o in get_settings().cors_allowed_origins.split(",") if o.strip()],
    allow_methods=["GET", "POST", "OPTIONS"],
    allow_headers=["*"],
    expose_headers=["X-Correlation-Id", "X-Request-Id"],
    max_age=3600,
)
Instrumentator().instrument(app).expose(app, include_in_schema=False, dependencies=[Depends(require_monitoring)])
web.install(app, settings.max_request_bytes)
app.include_router(router)
