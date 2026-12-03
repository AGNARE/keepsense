"""Сборка пояснительной записки KeepSense в .docx по образцу кафедры ПОКС."""
from __future__ import annotations

import json
import os
from pathlib import Path

from docx import Document
from docx.enum.section import WD_ORIENT, WD_SECTION
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_BREAK
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor

ROOT = Path(r"C:\Users\Tima\Projects\keepsense")
ASSETS = ROOT / "docs/report-assets"
SHOTS = ASSETS / "shots"
OUT = Path(os.environ.get("REPORT_OUT", str(ROOT / "docs/report/KeepSense_Пояснительная_записка.docx")))
OUT.parent.mkdir(parents=True, exist_ok=True)

FONT = "Times New Roman"
BODY_SIZE = Pt(14)
CAPTION_SIZE = Pt(12)
TABLE_SIZE = Pt(11)
ACCENT = RGBColor(0x1B, 0x4F, 0xA8)
DARK = RGBColor(0x0B, 0x16, 0x26)

figure_counter = {"n": 0}
table_counter = {"n": 0}


# --------------------------------------------------------------------------- базовые помощники
def set_run(run, size=BODY_SIZE, bold=False, italic=False, color=None, font=FONT):
    run.font.name = font
    run.font.size = size
    run.bold = bold
    run.italic = italic
    if color is not None:
        run.font.color.rgb = color
    rpr = run._element.get_or_add_rPr()
    rfonts = rpr.find(qn("w:rFonts"))
    if rfonts is None:
        rfonts = OxmlElement("w:rFonts")
        rpr.append(rfonts)
    for attr in ("w:ascii", "w:hAnsi", "w:cs", "w:eastAsia"):
        rfonts.set(qn(attr), font)


def add_par(container, text="", *, size=BODY_SIZE, bold=False, italic=False, align="justify",
            space_before=0, space_after=0, first_line=None, line_spacing=1.0, color=None, keep_with_next=False):
    paragraph = container.add_paragraph()
    paragraph.alignment = {
        "justify": WD_ALIGN_PARAGRAPH.JUSTIFY,
        "left": WD_ALIGN_PARAGRAPH.LEFT,
        "center": WD_ALIGN_PARAGRAPH.CENTER,
        "right": WD_ALIGN_PARAGRAPH.RIGHT,
    }[align]
    fmt = paragraph.paragraph_format
    fmt.space_before = Pt(space_before)
    fmt.space_after = Pt(space_after)
    fmt.line_spacing = line_spacing
    fmt.keep_with_next = keep_with_next
    if first_line is not None:
        fmt.first_line_indent = Cm(first_line)
    if text:
        run = paragraph.add_run(text)
        set_run(run, size=size, bold=bold, italic=italic, color=color)
    return paragraph


def heading(doc, text, level=1):
    paragraph = doc.add_heading(level=level)
    paragraph.alignment = WD_ALIGN_PARAGRAPH.LEFT
    paragraph.paragraph_format.space_before = Pt(12 if level == 1 else 8)
    paragraph.paragraph_format.space_after = Pt(6 if level == 1 else 4)
    paragraph.paragraph_format.keep_with_next = True
    paragraph.paragraph_format.keep_together = True
    run = paragraph.add_run(text)
    set_run(run, size=Pt(16) if level == 1 else Pt(14), bold=True, color=ACCENT if level == 1 else DARK)
    return paragraph


def bullets(doc, items):
    for item in items:
        paragraph = doc.add_paragraph(style="List Bullet")
        paragraph.paragraph_format.space_after = Pt(2)
        paragraph.alignment = WD_ALIGN_PARAGRAPH.JUSTIFY
        run = paragraph.add_run(item)
        set_run(run)


def add_field(paragraph, instruction, placeholder=""):
    run = paragraph.add_run()
    begin = OxmlElement("w:fldChar")
    begin.set(qn("w:fldCharType"), "begin")
    instr = OxmlElement("w:instrText")
    instr.set(qn("xml:space"), "preserve")
    instr.text = instruction
    separate = OxmlElement("w:fldChar")
    separate.set(qn("w:fldCharType"), "separate")
    text = OxmlElement("w:t")
    text.text = placeholder
    end = OxmlElement("w:fldChar")
    end.set(qn("w:fldCharType"), "end")
    run._element.append(begin)
    run._element.append(instr)
    run._element.append(separate)
    run._element.append(text)
    run._element.append(end)


def add_toc(doc):
    paragraph = doc.add_paragraph()
    add_field(paragraph, 'TOC \\o "1-2" \\h \\z \\u', "Оглавление обновится при открытии документа")


def figure(doc, path: Path, caption: str, width_cm: float = 16.0, max_height_cm: float = 18.6):
    if not path.exists():
        raise FileNotFoundError(path)
    from PIL import Image
    with Image.open(path) as image:
        pixel_width, pixel_height = image.size
    height_cm = width_cm * pixel_height / pixel_width
    if height_cm > max_height_cm:
        width_cm = max_height_cm * pixel_width / pixel_height
    paragraph = doc.add_paragraph()
    paragraph.alignment = WD_ALIGN_PARAGRAPH.CENTER
    paragraph.paragraph_format.space_before = Pt(6)
    paragraph.paragraph_format.keep_with_next = True
    run = paragraph.add_run()
    run.add_picture(str(path), width=Cm(width_cm))
    figure_counter["n"] += 1
    add_par(doc, f"Рис. {figure_counter['n']}. {caption}", size=CAPTION_SIZE, align="center", space_after=8)


def shade(cell, color_hex: str):
    tc_pr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:val"), "clear")
    shd.set(qn("w:color"), "auto")
    shd.set(qn("w:fill"), color_hex)
    tc_pr.append(shd)


def table(doc, headers, rows, caption=None, widths=None, font_size=TABLE_SIZE, status_column=None):
    if caption:
        table_counter["n"] += 1
        add_par(doc, f"Таблица {table_counter['n']} — {caption}", size=CAPTION_SIZE, align="left",
                space_before=6, space_after=3, keep_with_next=True)
    table_obj = doc.add_table(rows=1, cols=len(headers))
    table_obj.style = "Table Grid"
    table_obj.alignment = WD_TABLE_ALIGNMENT.CENTER
    table_obj.autofit = False
    header_row = table_obj.rows[0]
    tr_pr = header_row._tr.get_or_add_trPr()
    tbl_header = OxmlElement("w:tblHeader")
    tbl_header.set(qn("w:val"), "true")
    tr_pr.append(tbl_header)
    for index, header in enumerate(headers):
        cell = header_row.cells[index]
        cell.text = ""
        paragraph = cell.paragraphs[0]
        paragraph.alignment = WD_ALIGN_PARAGRAPH.CENTER
        run = paragraph.add_run(header)
        set_run(run, size=font_size, bold=True, color=DARK)
        shade(cell, "EAF0FF")
    for row in rows:
        added_row = table_obj.add_row()
        row_props = added_row._tr.get_or_add_trPr()
        row_props.append(OxmlElement('w:cantSplit'))
        cells = added_row.cells
        for index, value in enumerate(row):
            cells[index].text = ""
            paragraph = cells[index].paragraphs[0]
            paragraph.alignment = WD_ALIGN_PARAGRAPH.LEFT
            run = paragraph.add_run(str(value))
            set_run(run, size=font_size)
            if status_column is not None and index == status_column and str(value).startswith("✔"):
                paragraph.alignment = WD_ALIGN_PARAGRAPH.CENTER
                set_run(run, size=font_size, bold=True, color=RGBColor(0x0B, 0x7A, 0x5E))
                shade(cells[index], "E6F6EF")
    if widths:
        for column, width in zip(table_obj.columns, widths):
            for cell in column.cells:
                cell.width = Cm(width)
    add_par(doc, "", space_after=4)
    return table_obj


def page_number_footer(section):
    footer = section.footer
    paragraph = footer.paragraphs[0]
    paragraph.alignment = WD_ALIGN_PARAGRAPH.CENTER
    paragraph.text = ""
    add_field(paragraph, "PAGE", "1")
    for run in paragraph.runs:
        set_run(run, size=Pt(11))


# --------------------------------------------------------------------------- документ и титул
doc = Document()

section = doc.sections[0]
section.page_width = Cm(21)
section.page_height = Cm(29.7)
section.left_margin = Cm(3)
section.right_margin = Cm(1.5)
section.top_margin = Cm(2)
section.bottom_margin = Cm(2)

normal = doc.styles["Normal"]
normal.font.name = FONT
normal.font.size = BODY_SIZE
normal.paragraph_format.space_after = Pt(0)
normal.paragraph_format.line_spacing = 1.0
rpr = normal.element.get_or_add_rPr()
rfonts = rpr.find(qn("w:rFonts"))
if rfonts is None:
    rfonts = OxmlElement("w:rFonts")
    rpr.append(rfonts)
for attr in ("w:ascii", "w:hAnsi", "w:cs", "w:eastAsia"):
    rfonts.set(qn(attr), FONT)

for name, size in (("Heading 1", 16), ("Heading 2", 14), ("Heading 3", 14)):
    style = doc.styles[name]
    style.font.name = FONT
    style.font.size = Pt(size)
    style.font.bold = True
    style.font.color.rgb = DARK
    style.paragraph_format.space_before = Pt(10)
    style.paragraph_format.space_after = Pt(4)

# титульный лист
add_par(doc, "Министерство образования и науки Кыргызской Республики", align="center")
add_par(doc, "Кыргызский государственный технический университет", align="center")
add_par(doc, "им. И. Раззакова", align="center")
add_par(doc, "Факультет информационных технологий", align="center")
add_par(doc, "Кафедра «Программное обеспечение компьютерных систем»", align="center")
for _ in range(5):
    add_par(doc, "")
add_par(doc, "ОТЧЁТ", size=Pt(60), bold=True, align="center")
add_par(doc, "по дисциплине «Процесс проектирования и разработки ПО»", align="center")
add_par(doc, "")
add_par(doc, "Тема: «KeepSense — платформа удержания и мотивации сотрудников»", align="center", bold=True)
for _ in range(6):
    add_par(doc, "")
add_par(doc, "Выполнил: студент группы ПИ-3-18 Багылов А.", align="right")
add_par(doc, "Проверила: Мукашова Ж.С.", align="right")
for _ in range(7):
    add_par(doc, "")
add_par(doc, "Бишкек 2026", align="center", bold=True)
doc.add_page_break()

# оглавление
add_par(doc, "Оглавление", size=Pt(16), bold=True, align="center", space_after=8)
add_toc(doc)
doc.add_page_break()


