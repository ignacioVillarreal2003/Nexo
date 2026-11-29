FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 PIP_NO_CACHE_DIR=1 PIP_DEFAULT_TIMEOUT=120 PIP_RETRIES=10
WORKDIR /app
COPY requirements.txt constraints.txt ./
RUN pip install -r requirements.txt -c constraints.txt
COPY app ./app

RUN useradd --system --uid 10001 --home-dir /app nexo
USER nexo

EXPOSE 8097
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://localhost:8097/actuator/health')"
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8097", "--workers", "1", \
     "--timeout-graceful-shutdown", "20", "--no-server-header"]
