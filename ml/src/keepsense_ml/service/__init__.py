"""HTTP-слой ML-сервиса: FastAPI-приложение, безопасность, ошибки, логи."""

from keepsense_ml.service.app import app, create_app

__all__ = ["app", "create_app"]
