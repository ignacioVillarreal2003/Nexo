import logging
import re

from starlette.concurrency import run_in_threadpool

from . import heuristics
from ..infrastructure.article_reader import read_article
from ..core.config import Settings
from ..infrastructure.embeddings import Embedder, cosine
from ..domain.schemas import (AnalyzeRequest, AnalyzeResponse, BriefRequest, BriefResponse, CompareRequest,
                      CompareResponse, FeedGuessRequest, FeedGuessResponse, LlmAnalysis, NewSourceIdea,
                      SourceProfileRequest, SourceProfileResponse, TopicContext, TopicSuggestionRequest,
                      TopicSuggestionResponse, Verdict)

log = logging.getLogger(__name__)


def topic_text(topic: TopicContext) -> str:
    return f"{topic.name}. {topic.description or ''} {' '.join(topic.keywords)}".strip()


_HEADING = re.compile(r"^(?:#{1,6}\s*(.+?)|\*\*(.+?)\*\*:?)$")


def _block(line: str) -> str:
    line = " ".join(line.split())
    match = _HEADING.match(line)
    if match:
        heading = (match.group(1) or match.group(2)).strip(" *#:")
        return f"## {heading}" if heading else ""
    return line


def normalize_paragraphs(text: str | None) -> str:
    if not text:
        return ""
    blocks = [_block(p) for p in text.replace("\r", "").split("\n")]
    blocks = [b for b in blocks if b]
    while blocks and blocks[-1].startswith("## "):
        blocks.pop()
    return "\n\n".join(blocks)


def clean_points(points: list[str]) -> list[str]:
    cleaned = [p.strip().lstrip("-•*·").strip() for p in points or []]
    return [p for p in cleaned if p][:8]


def reading_minutes(text: str) -> int:
    return max(1, round(len(text.split()) / 200))


class ContentProcessor:

    def __init__(self, settings: Settings, embedder: Embedder, llm=None):
        self.settings = settings
        self.embedder = embedder
        self.llm = llm

    async def embed(self, texts: list[str]) -> list[list[float]]:
        return await run_in_threadpool(self.embedder.embed, texts)

    async def analyze(self, req: AnalyzeRequest) -> AnalyzeResponse:
        text = (req.text or "").strip()
        source_language = req.language or heuristics.detect_language(f"{req.title} {text}")
        output_language = self.settings.summary_language

        analysis: LlmAnalysis | None = None
        mode = "HEURISTIC"
        if self.llm is not None:
            try:
                analysis = await self.llm.analyze(req.topic, req.title, text, output_language)
                mode = "GEMINI"
            except Exception as exc:
                log.warning("Gemini no disponible, se usan heurísticas: %s", exc)
                mode = "HEURISTIC_FALLBACK"

        if analysis is not None:
            title = analysis.title.strip() or heuristics.clean_title(req.title)
            summary = analysis.summary.strip() or heuristics.extractive_summary(req.title, text)
            vectors = await self.embed([f"{title}. {summary}"])
            return AnalyzeResponse(
                relevant=analysis.relevant, relevance_score=round(analysis.relevance_score, 3),
                quality_score=round(analysis.quality_score, 3), title=title, summary=summary,
                title_en=(analysis.title_en or "").strip() or None, summary_en=(analysis.summary_en or "").strip() or None,
                keywords=analysis.keywords[:8], entities=analysis.entities[:8], language=output_language,
                mode=mode, reason=analysis.reason, embedding=vectors[0])

        title = heuristics.clean_title(req.title)
        summary = heuristics.extractive_summary(req.title, text)
        content_vec, topic_vec = await self.embed([f"{title}. {summary}", topic_text(req.topic)])
        similarity = cosine(content_vec, topic_vec)
        hits = heuristics.keyword_hits(req.topic.keywords + [req.topic.name], req.title, text)
        relevance = heuristics.relevance_score(similarity, hits)
        return AnalyzeResponse(
            relevant=relevance >= 0.5, relevance_score=relevance,
            quality_score=heuristics.quality_score(req.title, text), title=title, summary=summary,
            keywords=heuristics.keywords(req.title, text), entities=heuristics.entities(f"{req.title}. {text}"),
            language=source_language, mode=mode,
            reason=f"Similitud con el tópico {similarity:.2f}, {hits} palabras clave",
            embedding=content_vec)

    async def brief(self, req: BriefRequest, reader=read_article) -> BriefResponse | None:
        text = (req.text or "").strip()
        resolved_url, image_url = None, None
        if req.url and len(text) < self.settings.brief_min_text_chars:
            article = await reader(req.url)
            resolved_url = article.url if article.url != req.url else None
            image_url = article.image_url
            if len(article.text) > len(text):
                text = article.text
        published = req.published_at.date().isoformat() if req.published_at else None

        if self.llm is not None:
            try:
                b = await self.llm.brief(req.title, text, req.source_name, req.topic_name, published)
                detailed = normalize_paragraphs(b.detailed_summary)
                if detailed:
                    detailed_en = normalize_paragraphs(b.detailed_summary_en) or None
                    return BriefResponse(
                        title=b.title.strip() or heuristics.clean_title(req.title), title_en=b.title_en.strip() or None,
                        summary=b.summary.strip() or heuristics.extractive_summary(req.title, text),
                        summary_en=b.summary_en.strip() or None,
                        detailed_summary=detailed, detailed_summary_en=detailed_en,
                        key_points=clean_points(b.key_points), key_points_en=clean_points(b.key_points_en),
                        why_it_matters=b.why_it_matters.strip() or None,
                        why_it_matters_en=b.why_it_matters_en.strip() or None,
                        reading_minutes=reading_minutes(text), source_chars=len(text),
                        resolved_url=resolved_url, image_url=image_url, mode="GEMINI")
            except Exception as exc:
                log.warning("Gemini no disponible para el informe: %s", exc)
        if not req.allow_fallback:
            return None

        detailed, points = heuristics.extractive_brief(req.title, text)
        return BriefResponse(
            title=heuristics.clean_title(req.title), summary=heuristics.extractive_summary(req.title, text),
            detailed_summary=detailed, key_points=points, reading_minutes=reading_minutes(text),
            source_chars=len(text), resolved_url=resolved_url, image_url=image_url, mode="HEURISTIC")

    async def compare(self, req: CompareRequest) -> CompareResponse:
        if self.llm is not None:
            try:
                result = await self.llm.compare(req.previous, req.candidate)
                return CompareResponse(verdict=result.verdict, reason=result.reason, mode="GEMINI")
            except Exception as exc:
                log.warning("Gemini no disponible para comparar: %s", exc)
        a, b = await self.embed([f"{req.previous.title}. {req.previous.summary}",
                                 f"{req.candidate.title}. {req.candidate.summary}"])
        verdict, reason = heuristics.compare(req.previous.title, req.previous.published_at,
                                             req.candidate.title, req.candidate.published_at, cosine(a, b))
        return CompareResponse(verdict=Verdict(verdict), reason=reason, mode="HEURISTIC")

    async def profile_source(self, req: SourceProfileRequest) -> SourceProfileResponse:
        if self.llm is not None:
            try:
                p = await self.llm.profile_source(req)
                index = p.chosen_index if 0 <= p.chosen_index < len(req.candidates) else 0
                fallback = heuristics.source_name(req.candidates[index].title, req.page_title, req.page_url)
                return SourceProfileResponse(chosen_index=index, name=p.name.strip() or fallback,
                                             language=heuristics.language_code(p.language), mode="GEMINI")
            except Exception as exc:
                log.warning("Gemini no disponible para perfilar la fuente: %s", exc)
        feed = req.candidates[0]
        language = heuristics.language_code(feed.language) or heuristics.detect_language(" ".join(feed.item_titles))
        return SourceProfileResponse(chosen_index=0,
                                     name=heuristics.source_name(feed.title, req.page_title, req.page_url),
                                     language=language, mode="HEURISTIC")

    async def guess_feeds(self, req: FeedGuessRequest) -> FeedGuessResponse:
        if self.llm is not None:
            try:
                guess = await self.llm.guess_feeds(req)
                urls = [u.strip() for u in guess.urls if u.strip().startswith(("http://", "https://"))]
                return FeedGuessResponse(urls=list(dict.fromkeys(urls))[:5], mode="GEMINI")
            except Exception as exc:
                log.warning("Gemini no disponible para adivinar feeds: %s", exc)
        return FeedGuessResponse(urls=[], mode="HEURISTIC")

    async def suggest_topic(self, req: TopicSuggestionRequest) -> TopicSuggestionResponse:
        source_ids = {s.id for s in req.sources}
        if self.llm is not None:
            try:
                s = await self.llm.suggest_topic(req)
                known_names = {heuristics.fold(src.name) for src in req.sources}
                new_sources = [NewSourceIdea(name=n.name.strip(), page_url=n.page_url.strip()) for n in s.new_sources
                               if n.page_url.strip().startswith(("http://", "https://"))
                               and heuristics.fold(n.name.strip()) not in known_names][:4]
                category = s.category_id if s.category_id in {c.id for c in req.categories} else None
                return TopicSuggestionResponse(
                    name=s.name.strip()[:120] or req.name, description=s.description.strip(), keywords=list(dict.fromkeys(k.strip() for k in s.keywords if k.strip()))[:10],
                    search_query=s.search_query.strip()[:500], minimum_relevance=round(s.minimum_relevance, 2),
                    arxiv_categories=s.arxiv_categories.strip() or None, category_id=category,
                    existing_source_ids=[i for i in dict.fromkeys(s.existing_source_ids) if i in source_ids],
                    new_sources=new_sources, mode="GEMINI")
            except Exception as exc:
                log.warning("Gemini no disponible para sugerir el tópico: %s", exc)
        searches = [s.id for s in req.sources if s.type == "RSS_SEARCH"]
        return TopicSuggestionResponse(
            name=req.name, description=req.description or "", keywords=req.keywords or [req.name], search_query=req.name,
            minimum_relevance=0.55, existing_source_ids=searches, new_sources=[], mode="HEURISTIC")
