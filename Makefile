# KeepSense — команды разработки и запуска.
# Windows: команды рассчитаны на PowerShell/cmd; mvnw.cmd вызывается через cmd /c.

BACKEND_DIR := backend
FRONTEND_DIR := frontend
ML_DIR := ml
PORT ?= 8081

.PHONY: help train ml backend frontend dev-demo test test-backend test-ml test-frontend build seed shots

help:
	@echo "make train           — обучить 4 ML-модели на синтетике"
	@echo "make ml              — запустить ML-сервис (:8001)"
	@echo "make backend         — запустить бэкенд (профиль dev, встроенный PostgreSQL, :$(PORT))"
	@echo "make frontend        — запустить Vite dev-сервер (:5173, прокси на :$(PORT))"
	@echo "make seed            — наполнить демо-данными через API"
	@echo "make test            — все тесты (backend verify + pytest + vitest)"
	@echo "make build           — production-сборка SPA + jar"

train:
	cd $(ML_DIR) && uv sync && uv run python -m keepsense_ml.train --algorithm ALL --source synthetic --n 5000 --seed 42

ml:
	cd $(ML_DIR) && uv run uvicorn keepsense_ml.service.app:app --host 127.0.0.1 --port 8001

backend:
	cd $(BACKEND_DIR) && set SERVER_PORT=$(PORT) && set ML_BASE_URL=http://127.0.0.1:8001 && cmd /c "mvnw.cmd -DskipTests spring-boot:run"

frontend:
	cd $(FRONTEND_DIR) && npm run dev

seed:
	powershell -ExecutionPolicy Bypass -File scripts/demo-seed.ps1 -BaseUrl http://127.0.0.1:$(PORT)

test: test-backend test-ml test-frontend

test-backend:
	cd $(BACKEND_DIR) && cmd /c "mvnw.cmd -B -ntp verify"

test-ml:
	cd $(ML_DIR) && uv run pytest -q

test-frontend:
	cd $(FRONTEND_DIR) && npm run test:run

build:
	cd $(FRONTEND_DIR) && npm run build
	cd $(BACKEND_DIR) && cmd /c "mvnw.cmd -B -ntp -DskipTests package"
