# Состояние работы — 2 декабря 2026, 22:05

Краткая записка для продолжения завтра. Всё, что ниже, уже сделано и лежит в репозитории (кроме последнего коммита — см. п. 6).

## 1. Что готово

**Проект.** `C:\Users\Tima\Projects\keepsense`, ветка `master`, GitHub: https://github.com/AGNARE/keepsense (публичный, аккаунт AGNARE, `argenbagylov0@gmail.com`).

**Пояснительная записка** — `docs/report/`:
- `KeepSense_Пояснительная_записка.docx` — 54 страницы, 37 рисунков, 20 таблиц, оглавление с номерами страниц;
- `KeepSense_Пояснительная_записка.pdf` — та же версия, собрана LibreOffice Kit (2,9 МБ);
- исходники сборки: `build_report.py` (оформление, титул, стили) + `part1.py … part7.py` (разделы);
- `tools/` — генератор диаграммы Ганта, рендер Mermaid-схем, скриншоты приложения, скриншоты COCOMO, подсчёт SLOC.

**Структура записки** (повторяет эталон кафедры + добавленные разделы):
1. Введение (предметная область, проблемы, цель, задачи);
2. Планирование работ (WBS, диаграмма Ганта, риски);
3. Требования (роли, 42 функциональных требования, Use Case, 12 нефункциональных);
4. Обзор аналогов;
5. Проектирование (модель системы, диаграмма классов, алгоритмы, ER, интерфейс);
6. Реализация (стек, компоненты, развёртывание, 24 экрана);
7. Руководство пользователя;
8. Руководство программиста;
9. План тестирования — 55 ручных кейсов с зелёными отметками «✔» (то, что будем проходить с преподавателем);
10. Расчёт стоимости по COCOMO II (12 800 SLOC → 47,2 чел.-мес., 12,4 мес., 18 872 USD, скриншоты сайта);
11. Литература;
Приложение 1 — фрагменты кода.

**Данные для защиты.** Демо-стенд: `owner@demo.test`, `hr@demo.test`, `manager@demo.test`, `employee@demo.test`, пароль `Str0ngPassw0rd!`. Пороги риска в демо 12/20, лимит HR 10 000. Скриншоты сделаны на согласованном наборе данных.

## 2. Что осталось сделать завтра

1. **Проверить титул:** сейчас стоит «студент группы ПИ-3-18 Багылов А.» и «Проверила: Мукашова Ж.С.» — подтвердить группу и преподавателя, поправить при необходимости.
2. **Просмотреть оставшиеся страницы PDF** (проверены 2, 6, 8, 9, 20, 41, 42, 47). Особое внимание — страницы с таблицами и скриншотами; при находках правится `part*.py` и пересобирается.
3. **Формат `.doc`.** LibreOffice не умеет docx→doc, Word на этой машине зависает на сохранении в старый формат. Сейчас отданы `.docx` + `.pdf`. Если преподавателю принципиален `.doc`, варианты: (а) открыть docx в Word и «Сохранить как → Word 97-2003» вручную; (б) конвертировать на другом компьютере.
4. **Дописать ссылку на записку** в `README.md` и `docs/PROJECT-STATUS.md` (одна строка).
5. **Защита:** прогнать план тестирования из раздела 9 вместе с преподавателем, отмечать кейсы; заранее поднять стенд.

## 3. Как пересобрать записку

```powershell
$dir = 'C:\Users\Tima\Projects\keepsense\docs\report'
# 1) собрать docx (склеиваем части в один скрипт и запускаем)
$files = @('build_report.py','part1.py','part2.py','part3.py','part4.py','part5.py','part6.py','part7.py')
$all = @(); foreach ($f in $files) { $all += Get-Content (Join-Path $dir $f) }
Set-Content -Path (Join-Path $dir 'build_all.py') -Value $all -Encoding utf8
& 'C:\Users\Tima\.dsh\dsh-runtimes\dsh-primary-runtime\dependencies\python\python.exe' (Join-Path $dir 'build_all.py')

# 2) обновить оглавление в Word и сохранить; 3) собрать PDF
powershell -File (Join-Path $dir 'tools\finalize_report.ps1')
```

`finalize_report.ps1` делает шаги 2 и 3: обновляет поля и TOC, выставляет отступы и табуляцию оглавления, сохраняет docx, затем конвертирует в PDF через LibreOffice Kit.

## 4. Стенд для демонстрации

```powershell
# ML
cd C:\Users\Tima\Projects\keepsense\ml
$env:ML_INTERNAL_TOKEN='dev-internal-token'
uv run uvicorn keepsense_ml.service.app:app --host 127.0.0.1 --port 8001

# Backend + SPA
cd C:\Users\Tima\Projects\keepsense\backend
$env:SERVER_PORT='8081'; $env:ML_BASE_URL='http://127.0.0.1:8001'; $env:ML_INTERNAL_TOKEN='dev-internal-token'
cmd /c "mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=demo,dev"
```
Вход: http://localhost:8081/app/setup → создать организацию `owner@demo.test` / `Str0ngPassw0rd!`, остальные роли появятся сами.

## 5. Где что лежит

- скриншоты для записки — `docs/report-assets/shots/` (27 файлов, 2x);
- диаграммы — `docs/report-assets/*.png` (Гант, Use Case, классы, ER, компоненты, развёртывание, схемы риска и согласования);
- COCOMO — `docs/report-assets/cocomo-*.png`;
- аудит фактического состояния проекта — `docs/AUDIT-REPORT.md`;
- презентация на 20 минут — `C:\Users\Tima\Downloads\KeepSense_20min.pptx` (разбор был отдельно).

## 6. Последний коммит

Всё, что перечислено, закоммичено и отправлено на GitHub, кроме последней пересборки docx/pdf (антиразрыв строк таблиц) — её нужно закоммитить завтра первым делом:

```powershell
cd C:\Users\Tima\Projects\keepsense
git add -A
git commit -m "Пояснительная записка: запрет разрыва строк таблиц, обновлённые docx и pdf"
git push
```
