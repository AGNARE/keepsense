"""Починка абзаца об include/extend в part2.py."""
from pathlib import Path

path = Path(r"C:\Users\Tima\Projects\keepsense\docs\report\part2.py")
text = path.read_text(encoding="utf-8")
broken = text[text.index('add_par(doc, "На диаграмме пунктирные') : text.index('heading(doc, "3.3.')]
fixed = (
    'add_par(doc, "На диаграмме пунктирные стрелки с пометкой «include» показывают обязательные шаги, а «extend» — "\n'
    '             "расширение сценария согласования случаем утверждения сверх лимита. Такая запись соответствует "\n'
    '             "нотации UML и позволяет видеть, какие функции доступны каждой роли.")\n\n'
)
text = text.replace(broken, fixed)
path.write_text(text, encoding="utf-8")
print("fixed")
