"""Подсчёт SLOC по исходникам проекта (без тестов, зависимостей и артефактов сборки)."""
from pathlib import Path

ROOT = Path(r"C:\Users\Tima\Projects\keepsense")

def count(paths, comment_prefixes):
    total = 0
    files = 0
    for path in paths:
        files += 1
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
            if any(line.startswith(p) for p in comment_prefixes):
                continue
            total += 1
    return total, files

java_main = list((ROOT / "backend/src/main/java").rglob("*.java"))
java_test = list((ROOT / "backend/src/test/java").rglob("*.java"))
py = list((ROOT / "ml/src").rglob("*.py"))
ts = list((ROOT / "frontend/src").rglob("*.ts")) + list((ROOT / "frontend/src").rglob("*.tsx"))
css = list((ROOT / "frontend/src").rglob("*.css"))
sql = list((ROOT / "backend/src/main/resources/db/migration").rglob("*.sql"))
yml = list((ROOT / "backend/src/main/resources").rglob("*.yml"))

groups = [
    ("backend java (main)", java_main, ("//", "*")),
    ("backend java (test)", java_test, ("//", "*")),
    ("ml python", py, ("#",)),
    ("frontend ts/tsx", ts, ("//", "*")),
    ("frontend css", css, ("/*", "*")),
    ("sql migrations", sql, ("--",)),
    ("yaml config", yml, ("#",)),
]

total_all = 0
total_no_tests = 0
for name, files, prefixes in groups:
    sloc, count_files = count(files, prefixes)
    total_all += sloc
    if "test" not in name:
        total_no_tests += sloc
    print(f"{name:<22} files={count_files:>4}  SLOC={sloc:>6}")

print(f"{'ИТОГО (все)':<22} {'':>9}  SLOC={total_all:>6}")
print(f"{'ИТОГО (без тестов)':<22} {'':>9}  SLOC={total_no_tests:>6}")

# COCOMO 81 organic (для справки): E = 2.94 * KSLOC^1.05; D = 2.5 * E^0.38
for label, sloc in (("все", total_all), ("без тестов", total_no_tests)):
    k = sloc / 1000
    effort = 2.94 * (k ** 1.05)
    months = 2.5 * (effort ** 0.38)
    print(f"COCOMO81 organic [{label}]: {sloc} SLOC -> effort {effort:.1f} PM, schedule {months:.1f} мес")
