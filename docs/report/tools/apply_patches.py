"""Безопасное применение правок к исходникам записки (замена с проверкой количества)."""
from pathlib import Path

DIR = Path(r"C:\Users\Tima\Projects\keepsense\docs\report")

def patch(name, pairs):
    path = DIR / name
    text = path.read_text(encoding="utf-8")
    for old, new in pairs:
        count = text.count(old)
        if count == 0 and new in text:
            continue
        if count != 1:
            raise SystemExit(f"{name}: ожидалось 1 вхождение, найдено {count}: {old[:70]!r}")
        text = text.replace(old, new)
    path.write_text(text, encoding="utf-8")
    print(f"ok {name}: {len(pairs)} правок")

patch("build_report.py", [
    ("max_height_cm: float = 19.5", "max_height_cm: float = 18.6"),
    (
        "    paragraph.paragraph_format.keep_with_next = True\n    run = paragraph.add_run(text)",
        "    paragraph.paragraph_format.keep_with_next = True\n"
        "    paragraph.paragraph_format.keep_together = True\n"
        "    run = paragraph.add_run(text)",
    ),
    (
        "        cells = table_obj.add_row().cells",
        "        added_row = table_obj.add_row()\n"
        "        row_props = added_row._tr.get_or_add_trPr()\n"
        "        row_props.append(OxmlElement('w:cantSplit'))\n"
        "        cells = added_row.cells",
    ),
])

patch("part2.py", [
    (
        'figure(doc, ASSETS / "usecase.png", "Диаграмма вариантов использования", width_cm=13.0)',
        'figure(doc, ASSETS / "uml" / "usecase.png", "Диаграмма вариантов использования", width_cm=15.5)',
    ),
])

patch("part3.py", [
    (
        'figure(doc, ASSETS / "class.png", "Диаграмма основных классов предметной области", width_cm=15.2)',
        'figure(doc, ASSETS / "uml" / "class-domain.png", "Диаграмма основных классов предметной области", width_cm=16.0)',
    ),
    (
        'figure(doc, ASSETS / "riskflow.png", "Схема расчёта и сохранения оценки", width_cm=13.6)',
        'figure(doc, ASSETS / "uml" / "activity-risk.png", "Диаграмма деятельности: расчёт и сохранение оценки", width_cm=11.0)',
    ),
    (
        "рисунке 5.",
        "рисунке 6.",
    ),
    (
        "На рисунке 6 приведены основные сущности",
        "На рисунке 7 приведены основные сущности",
    ),
    (
        'figure(doc, ASSETS / "er.png", "Логическая модель данных (основные сущности)", width_cm=16.0)',
        'figure(doc, ASSETS / "uml" / "er-model.png", "Логическая модель данных (основные сущности)", width_cm=16.0)',
    ),
    (
        "Пример главного экрана приведён на рисунке 7:",
        "Пример главного экрана приведён на рисунке 8:",
    ),
    (
        "Экран радара (рисунок 8)",
        "Экран радара (рисунок 9)",
    ),
    (
        "(рисунок 9) — объяснение",
        "(рисунок 10) — объяснение",
    ),
])

patch("part4.py", [
    (
        'figure(doc, ASSETS / "components.png", "Диаграмма компонентов", width_cm=14.6)',
        'figure(doc, ASSETS / "uml" / "components.png", "Диаграмма компонентов", width_cm=15.6)',
    ),
    (
        "На рисунке 10 показаны компоненты системы",
        "На рисунке 11 показаны компоненты системы",
    ),
    (
        'figure(doc, ASSETS / "deployment.png", "Диаграмма развертывания", width_cm=15.4)',
        'figure(doc, ASSETS / "uml" / "deployment.png", "Диаграмма развертывания", width_cm=15.4)',
    ),
    (
        "поднимаются три контейнера и PostgreSQL (рисунок 11).",
        "поднимаются три контейнера и PostgreSQL (рисунок 12).",
    ),
    (
        "источник оценки (рисунок 8).",
        "источник оценки (рисунок 9).",
    ),
])

patch("part5.py", [
    (
        "рисунках 12 и 13.",
        "рисунках 13 и 14.",
    ),
])

patch("part7.py", [
    ("рисунке 36.", "рисунке 37."),
    ("рисунке 37.", "рисунке 38."),
])
