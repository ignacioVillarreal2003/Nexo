from datetime import datetime
from enum import Enum
from typing import Annotated

from pydantic import BaseModel, ConfigDict, Field, StringConstraints
from pydantic.alias_generators import to_camel

# Request limits: generous for real content (articles reach ~40k characters) but bounded, so a single call
# cannot make the service hold or embed arbitrarily large inputs.
Short = Annotated[str, StringConstraints(max_length=300)]
Line = Annotated[str, StringConstraints(max_length=2_000)]
Url = Annotated[str, StringConstraints(max_length=2_048)]
Paragraph = Annotated[str, StringConstraints(max_length=10_000)]
Article = Annotated[str, StringConstraints(max_length=150_000)]
Code = Annotated[str, StringConstraints(max_length=20)]


class CamelModel(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True)


class TopicContext(CamelModel):
    name: Short
    description: Line | None = None
    keywords: list[Short] = Field(default_factory=list, max_length=50)


class AnalyzeRequest(CamelModel):
    topic: TopicContext
    title: Line
    text: Article = ""
    url: Url | None = None
    published_at: datetime | None = None
    language: Code | None = None


class AnalyzeResponse(CamelModel):
    relevant: bool
    relevance_score: float
    quality_score: float
    title: str
    summary: str
    title_en: str | None = None
    summary_en: str | None = None
    keywords: list[str]
    entities: list[str]
    language: str
    mode: str
    reason: str | None = None
    embedding: list[float]


class ComparedItem(CamelModel):
    title: Line
    summary: Paragraph
    published_at: datetime | None = None


class CompareRequest(CamelModel):
    previous: ComparedItem
    candidate: ComparedItem


class Verdict(str, Enum):
    DUPLICATE = "DUPLICATE"
    UPDATE = "UPDATE"
    NEW = "NEW"


class CompareResponse(CamelModel):
    verdict: Verdict
    reason: str
    mode: str


class BriefRequest(CamelModel):
    title: Line
    text: Article = ""
    url: Url | None = None
    source_name: Short | None = None
    topic_name: Short | None = None
    published_at: datetime | None = None
    allow_fallback: bool = False


class BriefResponse(CamelModel):
    title: str
    title_en: str | None = None
    summary: str
    summary_en: str | None = None
    detailed_summary: str
    detailed_summary_en: str | None = None
    key_points: list[str]
    key_points_en: list[str] = Field(default_factory=list)
    why_it_matters: str | None = None
    why_it_matters_en: str | None = None
    reading_minutes: int
    source_chars: int
    resolved_url: str | None = None
    image_url: str | None = None
    mode: str


class EmbedRequest(CamelModel):
    texts: list[Paragraph] = Field(min_length=1, max_length=128)


class EmbedResponse(CamelModel):
    embeddings: list[list[float]]
    dimension: int


class FeedCandidate(CamelModel):
    url: Url
    title: Line | None = None
    description: Line | None = None
    language: Code | None = None
    item_titles: list[Line] = Field(default_factory=list, max_length=10)


class SourceProfileRequest(CamelModel):
    page_url: Url
    page_title: Line | None = None
    page_description: Line | None = None
    candidates: list[FeedCandidate] = Field(min_length=1, max_length=8)


class SourceProfileResponse(CamelModel):
    chosen_index: int
    name: str
    language: str | None = None
    mode: str


class FeedGuessRequest(CamelModel):
    page_url: Url
    page_title: Line | None = None


class FeedGuessResponse(CamelModel):
    urls: list[str]
    mode: str


class LlmFeedGuess(BaseModel):
    urls: list[str] = Field(description="Hasta 5 direcciones completas de feeds RSS o Atom probables del medio")


class TopicSuggestionScope(str, Enum):
    ALL = "ALL"
    GENERAL = "GENERAL"
    DETAILS = "DETAILS"
    SOURCES = "SOURCES"


class CatalogOption(CamelModel):
    id: Short
    name: Short


class SourceOption(CamelModel):
    id: Short
    name: Short
    type: Short
    language: Code | None = None


class TopicSuggestionRequest(CamelModel):
    name: str = Field(min_length=2, max_length=120)
    idea: str | None = Field(default=None, max_length=500)
    description: Line | None = None
    keywords: list[Short] = Field(default_factory=list, max_length=50)
    scope: TopicSuggestionScope = TopicSuggestionScope.ALL
    categories: list[CatalogOption] = Field(default_factory=list, max_length=200)
    sources: list[SourceOption] = Field(default_factory=list, max_length=1_000)
    selected_source_ids: list[Short] = Field(default_factory=list, max_length=1_000)


class NewSourceIdea(CamelModel):
    name: str
    page_url: str


class TopicSuggestionResponse(CamelModel):
    name: str
    description: str
    keywords: list[str]
    search_query: str
    minimum_relevance: float
    arxiv_categories: str | None = None
    category_id: str | None = None
    existing_source_ids: list[str]
    new_sources: list[NewSourceIdea]
    mode: str


class LlmNewSource(BaseModel):
    name: str = Field(description="Nombre del medio, por ejemplo 'Xataka'")
    page_url: str = Field(description="Dirección https de la portada del medio")


class LlmTopicSuggestion(BaseModel):
    name: str = Field(description="Nombre corto y claro del tópico para el lector, máximo 60 caracteres")
    description: str = Field(description="Una oración que describe el tópico para el lector, máximo 140 caracteres")
    keywords: list[str] = Field(description="6 a 10 palabras clave en español e inglés para buscar y evaluar notas")
    search_query: str = Field(description="Consulta para Google News con OR y comillas, máximo 200 caracteres")
    minimum_relevance: float = Field(ge=0.3, le=0.9, description="Relevancia mínima de 0.4 a 0.7; más alta si el tema es amplio")
    arxiv_categories: str = Field(description="Categorías de arXiv separadas por coma si el tema es científico, si no vacío")
    category_id: str = Field(description="Id de la categoría más adecuada de la lista, o vacío")
    existing_source_ids: list[str] = Field(description="Ids de las fuentes existentes que publican sobre el tema")
    new_sources: list[LlmNewSource] = Field(description="Hasta 4 medios reconocidos que no estén en la lista y cubran el tema")


class LlmSourceProfile(BaseModel):
    chosen_index: int = Field(ge=0, description="Índice del feed más general del medio (portada o últimas noticias)")
    name: str = Field(description="Nombre corto y reconocible del medio, sin 'RSS', 'Portada' ni sufijos de sección")
    language: str = Field(description="Código ISO 639-1 del idioma de las notas (es, en, pt...) o vacío si no se sabe")


class LlmAnalysis(BaseModel):
    relevant: bool = Field(description="True si el contenido trata realmente sobre el tópico")
    relevance_score: float = Field(ge=0, le=1, description="0 = nada relacionado, 1 = el tema central es el tópico")
    quality_score: float = Field(ge=0, le=1, description="Calidad informativa: sustancia, claridad, fuente fiable")
    title: str = Field(description="Título descriptivo y neutral, sin clickbait")
    summary: str = Field(description="Resumen fiel de 2 a 4 oraciones")
    title_en: str = Field(description="El mismo título traducido al inglés")
    summary_en: str = Field(description="El mismo resumen traducido al inglés")
    keywords: list[str] = Field(description="3 a 8 conceptos clave")
    entities: list[str] = Field(description="Personas, organizaciones, lugares o productos mencionados")
    reason: str = Field(description="Justificación breve de la relevancia")


class LlmBrief(BaseModel):
    title: str = Field(description="Título descriptivo y neutral en español")
    title_en: str = Field(description="El mismo título en inglés")
    summary: str = Field(description="Bajada en español: 2 a 3 oraciones con lo esencial")
    summary_en: str = Field(description="El mismo resumen breve en inglés")
    detailed_summary: str = Field(description="Recopilación completa en español: secciones con líneas \"## Subtítulo\" y párrafos separados por una línea en blanco")
    detailed_summary_en: str = Field(description="La misma recopilación en inglés, con los subtítulos traducidos")
    key_points: list[str] = Field(description="3 a 8 puntos clave en español, una oración con datos cada uno")
    key_points_en: list[str] = Field(description="Los mismos puntos clave en inglés, en el mismo orden")
    why_it_matters: str = Field(description="Por qué importa, en español: 1 a 2 oraciones. Vacío si el texto no lo permite")
    why_it_matters_en: str = Field(description="Lo mismo en inglés")


class LlmComparison(BaseModel):
    verdict: Verdict
    reason: str
