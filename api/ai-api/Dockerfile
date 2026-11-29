FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 PIP_NO_CACHE_DIR=1 PIP_DEFAULT_TIMEOUT=120 PIP_RETRIES=10 \
    HF_HOME=/models
WORKDIR /app

# torch CPU, pinned (avoids ~2 GB of CUDA dependencies).
RUN pip install torch==2.15.0 --index-url https://download.pytorch.org/whl/cpu
COPY requirements.txt requirements-ml.txt constraints.txt ./
RUN pip install -r requirements.txt -r requirements-ml.txt -c constraints.txt

# The embeddings model is baked into the image at an exact revision: no download on startup, and the vectors
# cannot change because someone uploaded a new version to the hub.
ARG EMBEDDING_MODEL=sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2
ARG EMBEDDING_MODEL_REVISION=e8f8c211226b894fcb81acc59f3b34ba3efd5f42
RUN python -c "from sentence_transformers import SentenceTransformer; \
SentenceTransformer('${EMBEDDING_MODEL}', revision='${EMBEDDING_MODEL_REVISION}', device='cpu')"
ENV HF_HUB_OFFLINE=1 TRANSFORMERS_OFFLINE=1

COPY app ./app

RUN useradd --system --uid 10001 --home-dir /app nexo && chown -R nexo:nexo /models
USER nexo

EXPOSE 8096
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://localhost:8096/actuator/health')"
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8096", "--workers", "1", \
     "--timeout-graceful-shutdown", "20", "--no-server-header"]
