"""Перенос диаграммы деятельности ближе к началу 5.3, чтобы не было пустой страницы."""
from pathlib import Path

path = Path(r"C:\Users\Tima\Projects\keepsense\docs\report\part3.py")
text = path.read_text(encoding="utf-8")

figure_line = 'figure(doc, ASSETS / "uml" / "activity-risk.png", "Диаграмма деятельности (дорожки): расчёт оценки и уведомление", width_cm=15.4)'
anchor = 'add_par(doc, "Нагрузка рассчитывается как отношение оставшихся оценок по открытым задачам к доступной ёмкости "'

if figure_line not in text:
    raise SystemExit("figure line not found")
if text.count(anchor) != 1:
    raise SystemExit("anchor count != 1")

text = text.replace("\n" + figure_line, "", 1)
text = text.replace(anchor, figure_line + "\n" + anchor, 1)
path.write_text(text, encoding="utf-8")
print("moved")
