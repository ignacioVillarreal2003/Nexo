import logging
import threading
from typing import Protocol

import numpy as np

log = logging.getLogger(__name__)


class EmbeddingsUnavailableError(RuntimeError):
    """The model itself cannot be loaded: nothing can be analysed until that is fixed."""


class Embedder(Protocol):
    dimension: int

    def embed(self, texts: list[str]) -> list[list[float]]: ...


class SentenceTransformerEmbedder:

    def __init__(self, model_name: str, dimension: int, revision: str | None = None):
        self.model_name = model_name
        self.dimension = dimension
        self._model = None
        self._lock = threading.Lock()
        self.revision = revision
        self.ready = False
        self.failure: str | None = None

    def _load(self):
        if self._model is None:
            with self._lock:
                if self._model is None:
                    from sentence_transformers import SentenceTransformer

                    log.info("Cargando modelo de embeddings %s", self.model_name)
                    model = SentenceTransformer(self.model_name, device="cpu", revision=self.revision or None)
                    dim = model.get_sentence_embedding_dimension()
                    if dim != self.dimension:
                        raise RuntimeError(
                            f"El modelo produce vectores de {dim} dimensiones; la base de datos espera {self.dimension}")
                    self._model = model
        return self._model

    def warm_up(self) -> None:
        try:
            self.embed(["warm up"])
            self.ready = True
        except Exception as exc:
            self.failure = str(exc)
            log.exception("The embeddings model could not be loaded")

    def embed(self, texts: list[str]) -> list[list[float]]:
        try:
            model = self._load()
        except Exception as exc:
            raise EmbeddingsUnavailableError(str(exc)) from exc
        vectors = model.encode(texts, normalize_embeddings=True, batch_size=32, show_progress_bar=False)
        return np.asarray(vectors, dtype=np.float32).round(6).tolist()


def cosine(a: list[float], b: list[float]) -> float:
    va, vb = np.asarray(a), np.asarray(b)
    denom = float(np.linalg.norm(va) * np.linalg.norm(vb))
    return float(va @ vb / denom) if denom else 0.0
