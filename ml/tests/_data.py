"""Константы тестов, общие для conftest и модулей проверок."""

from __future__ import annotations

#: Токен тестового сервиса.
TOKEN = "test-internal-token"

AUTH_HEADERS = {"X-Internal-Token": TOKEN}

#: Валидный вектор из ТЗ 9.4.
TYPICAL_FEATURES: dict[str, float] = {
    "salary_ratio": 0.8,
    "workload_index": 1.3,
    "kpi_score": 45,
    "tenure_months": 9,
    "satisfaction": 0.4,
    "missed_1on1_ratio": 0.5,
    "overtime_ratio": 0.2,
}

#: Минимальное тело запроса скоринга с одной записью.
def score_payload(algorithm: str = "LOGREG", features: dict[str, float] | None = None) -> dict:
    """Тело запроса скоринга; ``features={}`` — осознанно пустой набор."""
    return {
        "feature_schema_version": 1,
        "algorithm": algorithm,
        "items": [
            {
                "ref": "emp-1",
                "features": dict(TYPICAL_FEATURES if features is None else features),
            }
        ],
    }
