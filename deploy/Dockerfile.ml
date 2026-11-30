# KeepSense ML service: модель обучается при сборке, артефакты едут в образ.
FROM python:3.12-slim AS base
ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    UV_COMPILE_BYTECODE=1 \
    UV_LINK_MODE=copy
COPY --from=ghcr.io/astral-sh/uv:0.5.11 /uv /uvx /bin/
WORKDIR /app
COPY ml/pyproject.toml ml/uv.lock* ./
RUN uv sync --frozen --no-install-project --no-dev || uv sync --no-install-project --no-dev
COPY ml/ ./
RUN uv sync --no-dev
RUN uv run python -m keepsense_ml.train --algorithm ALL --source synthetic --n 5000 --seed 42 \
    && adduser --system --uid 10001 --group ml
USER ml
EXPOSE 8001
HEALTHCHECK --interval=30s --timeout=5s --retries=3 \
  CMD ["sh", "-c", "python -c \"import urllib.request,sys; sys.exit(0 if urllib.request.urlopen('http://127.0.0.1:8001/v1/health').status==200 else 1)\""]
CMD ["uv", "run", "uvicorn", "keepsense_ml.service.app:app", "--host", "0.0.0.0", "--port", "8001"]
