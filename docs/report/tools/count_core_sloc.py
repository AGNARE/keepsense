"""Оценка «уникальной логики»: SLOC без тестов, DTO/сущностей/репозиториев, стилей и типов."""
from pathlib import Path

ROOT = Path(r"C:\Users\Tima\Projects\keepsense")

def sloc(path: Path, prefixes=("//", "*")) -> int:
    total = 0
    in_block = False
    for raw in path.read_text(encoding="utf-8", errors="ignore").splitlines():
        line = raw.strip()
        if not line:
            continue
        if in_block:
            if "*/" in line:
                in_block = False
            continue
        if line.startswith("/*"):
            in_block = "*/" not in line
            continue
        if any(line.startswith(p) for p in prefixes):
            continue
        total += 1
    return total

skip_java_dirs = ("/domain/", "/repo/", "/api/", "/dto/")
core_java = 0
typ_java = 0
for path in (ROOT / "backend/src/main/java").rglob("*.java"):
    value = sloc(path)
    text_path = str(path).replace("\\", "/")
    if any(fragment in text_path for fragment in skip_java_dirs):
        typ_java += value
    else:
        core_java += value

core_ts = typ_ts = 0
for path in list((ROOT / "frontend/src").rglob("*.ts")) + list((ROOT / "frontend/src").rglob("*.tsx")):
    value = sloc(path)
    if path.name in ("types.ts",) or "/test/" in str(path).replace("\\", "/"):
        typ_ts += value
    else:
        core_ts += value

css = sum(sloc(p, ("/*", "*")) for p in (ROOT / "frontend/src").rglob("*.css"))
ml = sum(sloc(p, ("#",)) for p in (ROOT / "ml/src").rglob("*.py"))
sql = sum(sloc(p, ("--",)) for p in (ROOT / "backend/src/main/resources/db/migration").rglob("*.sql"))

print(f"Java core (сервисы/контроллеры/политики): {core_java}")
print(f"Java типовое (domain/repo/api-DTO):        {typ_java}")
print(f"TS/TSX core (экраны, хуки):                {core_ts}")
print(f"TS типовое (types.ts, тесты):               {typ_ts}")
print(f"CSS:                                       {css}")
print(f"ML python:                                 {ml}")
print(f"SQL:                                       {sql}")
print(f"ИТОГО уникальной логики: {core_java + core_ts + ml + sql}")
