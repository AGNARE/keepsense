"""Диаграмма Ганта проекта KeepSense в стиле таблицы MS Project."""
from datetime import date, timedelta
from pathlib import Path

import matplotlib.dates as mdates
import textwrap
import matplotlib.pyplot as plt
from matplotlib.patches import Patch

OUT = Path(r"C:\Users\Tima\Projects\keepsense\docs\report-assets")
OUT.mkdir(parents=True, exist_ok=True)

tasks = [
    ("Анализ предметной области и требований", date(2026, 10, 5), 5),
    ("Планирование работ и оценка трудоёмкости", date(2026, 10, 12), 3),
    ("Проектирование архитектуры и модели данных", date(2026, 10, 15), 5),
    ("Каркас приложения и подсистема доступа", date(2026, 10, 22), 7),
    ("Модули организации, проектов и сигналов", date(2026, 11, 2), 8),
    ("Оценка риска, ML-сервис и рекомендации", date(2026, 11, 9), 8),
    ("Действия, согласование и бюджет", date(2026, 11, 19), 7),
    ("Опросы, встречи 1:1 и уведомления", date(2026, 11, 25), 5),
    ("Импорт данных и аналитика", date(2026, 12, 2), 4),
    ("Интерфейс: очередь, радар, карточки", date(2026, 11, 5), 10),
    ("Тестирование сценариев работы", date(2026, 12, 8), 4),
    ("Документация и подготовка к защите", date(2026, 12, 14), 4),
]
for name, start, days in tasks:
    pass

fig, (ax_table, ax_bars) = plt.subplots(
    1, 2, figsize=(16, 7.6), gridspec_kw={"width_ratios": [1.5, 2.0], "wspace": 0.02}
)

height = len(tasks)
ax_table.set_xlim(0, 1)
ax_table.set_ylim(-0.7, height - 0.3)
ax_table.invert_yaxis()
ax_table.axis("off")

headers = ["№", "Название задачи", "Длит.", "Начало", "Окончание"]
col_x = [0.005, 0.055, 0.635, 0.745, 0.865]
header_y = -0.55
for x, header in zip(col_x, headers):
    ax_table.text(x, header_y, header, fontsize=9.5, fontweight="bold", va="center", color="#1B2B44")
ax_table.plot([0, 1], [-0.35, -0.35], color="#9fb0c8", linewidth=0.8)

for index, (name, start, days) in enumerate(tasks):
    y = index + 0.1
    end = start + timedelta(days=days - 1)
    values = [str(index + 1), name, f"{days} дн.", start.strftime("%d.%m"), end.strftime("%d.%m")]
    for x, value in zip(col_x, values):
        ax_table.text(x, y, value, fontsize=9, va="center", color="#1B2B44")
    ax_table.plot([0, 1], [index + 0.55, index + 0.55], color="#e2e8f0", linewidth=0.6)

start_all = min(t[1] for t in tasks) - timedelta(days=2)
end_all = max(t[1] + timedelta(days=t[2] - 1) for t in tasks) + timedelta(days=2)
ax_bars.set_xlim(start_all, end_all)
ax_bars.set_ylim(-0.7, height - 0.3)
ax_bars.invert_yaxis()

week_start = start_all - timedelta(days=start_all.weekday())
while week_start <= end_all:
    if week_start.weekday() == 0:
        ax_bars.axvspan(week_start, week_start + timedelta(days=7), color="#f7f9fc", zorder=0)
        ax_bars.axvline(week_start, color="#e2e8f0", linewidth=0.8, zorder=1)
    week_start += timedelta(days=7)

for index, (name, start, days) in enumerate(tasks):
    ax_bars.barh(index + 0.1, days, left=start, height=0.52, color="#5B8DEF", edgecolor="#1B4FA8", linewidth=0.6, zorder=3)
    ax_bars.plot([start], [index + 0.1], marker="D", markersize=3.5, color="#1B4FA8", zorder=4)

ax_bars.xaxis.set_major_locator(mdates.WeekdayLocator(byweekday=mdates.MO))
ax_bars.xaxis.set_major_formatter(mdates.DateFormatter("%d.%m"))
ax_bars.tick_params(axis="x", labelsize=8.5, colors="#44546A")
ax_bars.set_yticks([])
ax_bars.grid(axis="x", color="#eef2f8", linewidth=0.6)
for spine in ("top", "right", "left"):
    ax_bars.spines[spine].set_visible(False)
ax_bars.spines["bottom"].set_color("#9fb0c8")

legend = [Patch(facecolor="#5B8DEF", edgecolor="#1B4FA8", label="Работа по задаче")]
ax_bars.legend(handles=legend, loc="lower right", fontsize=8.5, frameon=False)
fig.suptitle("План-график разработки KeepSense (октябрь — декабрь 2026)", fontsize=13, fontweight="bold", color="#0B1626", y=0.97)
fig.subplots_adjust(left=0.01, right=0.99, top=0.91, bottom=0.06)
fig.savefig(OUT / "gantt.png", dpi=170, facecolor="white")
print("saved", OUT / "gantt.png")
