# =========================================================================== 10. СТОИМОСТЬ
doc.add_page_break()
heading(doc, "10. Расчёт стоимости программы", 1)
add_par(doc, "Для оценки трудоёмкости и стоимости использована модель COCOMO II (Constructive Cost Model), "
             "предложенная Барри Боэмом. Модель оценивает трудоёмкость разработки как функцию размера программы, "
             "скорректированную набором драйверов затрат: надёжность, сложность, опыт команды, ограничения "
             "времени и другие. Расчёт выполнен на открытом калькуляторе по адресу "
             "http://softwarecost.org/tools/COCOMO/.")
add_par(doc, "Размер программы измерялся в исходных строках кода. Общий объём исходников проекта — около 46,5 "
             "тысячи строк без тестов (серверная часть, интерфейс, ML-сервис, миграции базы). Значительная часть "
             "этого объёма приходится на типовые слои: сущности, объекты передачи данных, репозитории, стили и "
             "сгенерированные артефакты. Для оценки по модели принят размер нового кода 12 800 строк — объём, "
             "написанный с нуля и содержащий уникальную логику: правила доступа и согласования, расчёт признаков "
             "и оценки, рекомендации, интерфейс и ML-сервис. Такое допущение консервативно и зафиксировано в "
             "журнале решений проекта.")
add_par(doc, "COCOMO различает три класса проектов: органический (небольшая команда, гибкие требования), "
             "полуразделённый (средняя команда, смешанные требования) и встроенный (жёсткие ограничения "
             "по аппаратному и программному окружению). Разработка KeepSense велась небольшой командой "
             "без жёстких внешних ограничений, поэтому выбран органический класс.")
add_par(doc, "Проект относится к органическому классу: небольшая команда, отсутствие жёстких внешних ограничений, "
             "гибкие требования. В качестве метода измерения размера выбраны исходные строки кода, коэффициент "
             "стоимости одного человеко-месяца принят равным 400 долларам США — ориентир для разработчика "
             "начального и среднего уровня в регионе.")

heading(doc, "10.1. Входные данные", 2)
add_par(doc, "В таблице 18 приведены значения драйверов, использованные в расчёте. Большинство параметров "
             "оставлено на номинальном уровне; сплочённость команды повышена, так как над проектом работал "
             "один исполнитель с полным контекстом задачи.")
table(
    doc,
    ["Параметр", "Значение", "Пояснение"],
    [
        ["Размер нового кода", "12 800 SLOC", "Уникальная логика без типовых слоёв и тестов"],
        ["Стоимость человеко-месяца", "400 USD", "Ориентир по региону"],
        ["Архитектура и разрешение рисков", "Nominal", "Архитектура определена до разработки"],
        ["Сплочённость команды", "High", "Один исполнитель, полный контекст"],
        ["Требуемая надёжность", "Nominal", "Внутренняя система, не критичная к отказам"],
        ["Сложность продукта", "Nominal", "Правила и расчёты средней сложности"],
        ["Опыт команды", "Nominal", "Есть опыт веб-разработки"],
        ["Ограничения по времени", "Nominal", "Сроки учебного проекта"],
        ["Прочее", "Nominal", "Платформа, инструменты, мобильность"],
    ],
    caption="Входные данные для расчёта COCOMO",
    widths=[6.2, 3.4, 6.9],
)
add_par(doc, "Экран ввода исходных данных на сайте калькулятора приведён на рисунке 38.")
figure(doc, ASSETS / "cocomo-02-inputs.png", "Ввод размера программы и драйверов затрат", width_cm=15.6)

heading(doc, "10.2. Результаты расчёта", 2)
add_par(doc, "После нажатия кнопки расчёта калькулятор выдал значения, приведённые в таблице 19. Экран "
             "результатов показан на рисунке 35.")
table(
    doc,
    ["Показатель", "Значение"],
    [
        ["Трудоёмкость разработки", "47,2 человеко-месяца"],
        ["Календарный график", "12,4 месяца"],
        ["Стоимость разработки", "18 872 доллара США"],
        ["Общий эквивалентный размер", "12 800 SLOC"],
        ["Коэффициент корректировки усилий (EAF)", "1,00"],
    ],
    caption="Результаты расчёта по COCOMO",
    widths=[9.4, 7.1],
)
figure(doc, ASSETS / "cocomo-03-result.png", "Результаты расчёта на сайте калькулятора", width_cm=15.8)
add_par(doc, "Распределение трудозатрат по фазам, которое выдаёт калькулятор, приведено в таблице 20: основная "
             "часть усилий приходится на фазы уточнения и конструирования.")
table(
    doc,
    ["Фаза", "Трудоёмкость, чел.-мес.", "Длительность, мес.", "Стоимость, USD"],
    [
        ["Начало (Inception)", "2,8", "1,5", "1 132"],
        ["Уточнение (Elaboration)", "11,3", "4,6", "4 529"],
        ["Конструирование (Construction)", "35,9", "7,7", "14 343"],
        ["Внедрение (Transition)", "5,7", "1,5", "2 265"],
    ],
    caption="Распределение трудозатрат по фазам",
    widths=[6.4, 4.0, 3.4, 3.0],
)

heading(doc, "10.3. Обсуждение результата", 2)
add_par(doc, "Полученная оценка — 47 человеко-месяцев и около 18,9 тысячи долларов — соответствует разработке "
             "системы такого объёма силами небольшой команды. Для учебного проекта календарные сроки были "
             "значительно короче, поскольку часть работы выполнялась с использованием готовых библиотек, "
             "каркасов и генерации типового кода; модель COCOMO калибрована на промышленные проекты и не "
             "учитывает эти особенности. Поэтому результат следует рассматривать как оценку стоимости продукта "
             "при промышленной разработке, а не как отчёт о фактически затраченном времени.")
add_par(doc, "Для сравнения: рыночная разработка аналогичной системы силами подрядчика в регионе оценивается "
             "примерно в 20–30 тысяч долларов при сроке от шести месяцев; расчёт по модели попадает в этот "
             "диапазон. Основные статьи затрат — конструирование (около 70 процентов) и уточнение требований, "
             "что соответствует практике: наибольший объём работы приходится на реализацию и отладку правил "
             "согласования, расчёта риска и интерфейса.")

# =========================================================================== ЛИТЕРАТУРА
doc.add_page_break()
heading(doc, "11. Используемая литература", 1)
references = [
    "Боэм Б. Инженерное проектирование программного обеспечения. — М.: Радио и связь, 1985. — 512 с.",
    "Брукс Ф. Мифический человеко-месяц, или Как создаются программные системы. — СПб.: Символ-Плюс, 2010. — 304 с.",
    "Фаулер М. Архитектура корпоративных программных приложений. — М.: Вильямс, 2006. — 544 с.",
    "ГОСТ 34.602-89. Информационная технология. Комплекс стандартов на автоматизированные системы. Техническое задание на создание автоматизированной системы. — М.: Изд-во стандартов, 1989.",
    "ГОСТ Р 57193-2016. Системная и программная инженерия. Процессы жизненного цикла программных средств. — М.: Стандартинформ, 2016.",
    "Spring Boot Reference Documentation. URL: https://docs.spring.io/spring-boot/docs/current/reference/html/",
    "Spring Security Reference. URL: https://docs.spring.io/spring-security/reference/",
    "React Documentation. URL: https://react.dev/",
    "FastAPI Documentation. URL: https://fastapi.tiangolo.com/",
    "PostgreSQL Documentation. URL: https://www.postgresql.org/docs/16/",
    "scikit-learn User Guide. URL: https://scikit-learn.org/stable/user_guide.html",
    "COCOMO II — Constructive Cost Model: online calculator. URL: http://softwarecost.org/tools/COCOMO/",
]
for index, reference in enumerate(references, start=1):
    paragraph = doc.add_paragraph()
    paragraph.paragraph_format.space_after = Pt(4)
    paragraph.alignment = WD_ALIGN_PARAGRAPH.JUSTIFY
    run = paragraph.add_run(f"{index}. {reference}")
    set_run(run, size=Pt(13))

# =========================================================================== ПРИЛОЖЕНИЕ
doc.add_page_break()
heading(doc, "Приложение 1. Основные фрагменты кода", 1)
add_par(doc, "Ниже приведены фрагменты, иллюстрирующие ключевые решения: политику согласования, резервный "
             "расчёт вероятности и расчёт признака нагрузки.")

def code_block(caption: str, code: str):
    add_par(doc, caption, size=Pt(12), italic=True, space_before=8, space_after=2)
    for line in code.strip("\n").split("\n"):
        paragraph = doc.add_paragraph()
        paragraph.paragraph_format.space_after = Pt(0)
        paragraph.paragraph_format.left_indent = Cm(1.0)
        run = paragraph.add_run(line if line else " ")
        run.font.name = "Consolas"
        run.font.size = Pt(9)
        run.font.color.rgb = RGBColor(0x1B, 0x2B, 0x44)


code_block("Фрагмент 1. Правила выбора утверждающего (фрагмент политики)", '''
public Route routeFor(HrAction action, boolean singleOwner) {
    boolean requiresMoney = action.getType() == ActionType.BONUS
            && action.getAmount() != null
            && action.getAmount().signum() > 0;
    if (!requiresMoney) {
        if (action.getProposedBy() != null
                && roleOf(action.getProposedBy()) == Role.MANAGER) {
            return Route.hr(Role.HR);
        }
        return Route.autoApproved();
    }
    if (singleOwner) {
        return Route.selfApproved();
    }
    boolean aboveLimit = action.getAmount().compareTo(limit) > 0;
    return aboveLimit ? Route.owner() : Route.hr(Role.HR);
}
''')

code_block("Фрагмент 2. Резервный расчёт вероятности по правилам", '''
public static double probability(Map<String, Double> features) {
    double salaryGap = clamp((1.0 - value(features, "salary_ratio")) / 0.5, 0, 1);
    double workload = clamp((value(features, "workload_index") - 0.6) / 0.8, 0, 1);
    double lowKpi = clamp((70.0 - value(features, "kpi_score")) / 50.0, 0, 1);
    double shortTenure = clamp((18.0 - value(features, "tenure_months")) / 18.0, 0, 1);
    double lowSatisfaction = clamp((0.6 - value(features, "satisfaction")) / 0.6, 0, 1);
    double missed = clamp(value(features, "missed_1on1_ratio"), 0, 1);
    double overtime = clamp(value(features, "overtime_ratio") / 0.3, 0, 1);
    return clamp(WEIGHTS.get("salary_ratio") * salaryGap
            + WEIGHTS.get("workload_index") * workload
            + WEIGHTS.get("kpi_score") * lowKpi
            + WEIGHTS.get("tenure_months") * shortTenure
            + WEIGHTS.get("satisfaction") * lowSatisfaction
            + WEIGHTS.get("missed_1on1_ratio") * missed
            + WEIGHTS.get("overtime_ratio") * overtime, 0, 1);
}
''')

code_block("Фрагмент 3. Расчёт индекса нагрузки", '''
double remaining = 0;
for (Task task : openTasks) {
    double weight = switch (task.getStatus()) {
        case TODO -> 1.0;
        case IN_PROGRESS -> 0.5;
        case REVIEW -> 0.15;
        default -> 0.0;
    };
    remaining += task.getEstimateHours() * weight;
}
double capacity = workingHoursPerDay * workingDays(14) - absenceHours;
double workload = capacity <= 0 ? 2.0 : remaining / capacity;
''')

doc.core_properties.title = "KeepSense — пояснительная записка"
doc.core_properties.author = "Багылов А."
doc.core_properties.subject = "Процесс проектирования и разработки ПО"
doc.core_properties.keywords = "KeepSense, удержание, мотивация, риск, COCOMO"

# нумерация страниц во всех секциях
for section_item in doc.sections:
    page_number_footer(section_item)
    section_item.different_first_page_header_footer = False

doc.save(str(OUT))
print("saved:", OUT)
print("figures:", figure_counter["n"], "tables:", table_counter["n"])
