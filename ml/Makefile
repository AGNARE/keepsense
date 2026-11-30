# KeepSense ML — короткие команды для разработки.
# Windows: make из Git for Windows / MSYS2. Без make — те же команды через uv.

PY := uv run python

.PHONY: sync train test lint type report vectors serve clean

sync:
	uv sync

train:
	$(PY) -m keepsense_ml.train --algorithm ALL --source synthetic --n 5000 --seed 42

test:
	uv run pytest -q

lint:
	uv run ruff check .

type:
	uv run mypy

vectors:
	$(PY) scripts/generate_test_vectors.py

serve:
	$(PY) -m uvicorn keepsense_ml.service.app:app --port 8001

clean:
	rm -rf models/*/20* reports/*.md
