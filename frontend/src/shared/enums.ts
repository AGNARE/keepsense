/**
 * Словарь значений перечислений (UX-8): коды с сервера никогда не показываются пользователю.
 * Тон бейджа — по таблице соответствия статусов ТЗ 10.3.
 */

export type Tone = 'neutral' | 'ok' | 'warn' | 'danger' | 'brand' | 'ai' | 'outline'

interface Meta {
  label: string
  tone: Tone
}

const map = <T extends Record<string, Meta>>(value: T) => value

export const ROLES = map({
  OWNER: { label: 'Владелец', tone: 'brand' },
  HR: { label: 'HR', tone: 'brand' },
  MANAGER: { label: 'Руководитель', tone: 'neutral' },
  EMPLOYEE: { label: 'Сотрудник', tone: 'neutral' },
})

export const RISK_LEVELS = map({
  LOW: { label: 'Низкий', tone: 'ok' },
  MEDIUM: { label: 'Средний', tone: 'warn' },
  HIGH: { label: 'Высокий', tone: 'danger' },
  NONE: { label: 'Нет оценки', tone: 'neutral' },
})

export const ACTION_STATUSES = map({
  PROPOSED: { label: 'На согласовании', tone: 'brand' },
  APPROVED: { label: 'Утверждено', tone: 'ok' },
  REJECTED: { label: 'Отклонено', tone: 'danger' },
  DONE: { label: 'Выполнено', tone: 'ok' },
  CANCELLED: { label: 'Отменено', tone: 'neutral' },
})

export const ACTION_TYPES = map({
  RETENTION_MEASURE: { label: 'Мера удержания', tone: 'brand' },
  BONUS: { label: 'Поощрение', tone: 'ai' },
})

export const OUTCOMES = map({
  EFFECTIVE: { label: 'Сработало', tone: 'ok' },
  PARTIAL: { label: 'Частично', tone: 'warn' },
  NOT_EFFECTIVE: { label: 'Не сработало', tone: 'danger' },
  UNKNOWN: { label: 'Неизвестно', tone: 'neutral' },
})

export const TASK_STATUSES = map({
  TODO: { label: 'К выполнению', tone: 'neutral' },
  IN_PROGRESS: { label: 'В работе', tone: 'brand' },
  REVIEW: { label: 'На проверке', tone: 'warn' },
  DONE: { label: 'Готово', tone: 'ok' },
})

export const PRIORITIES = map({
  LOW: { label: 'Низкий', tone: 'neutral' },
  NORMAL: { label: 'Обычный', tone: 'neutral' },
  HIGH: { label: 'Высокий', tone: 'warn' },
  CRITICAL: { label: 'Критический', tone: 'danger' },
})

export const GRADES = map({
  JUNIOR: { label: 'Младший', tone: 'neutral' },
  MIDDLE: { label: 'Средний', tone: 'neutral' },
  SENIOR: { label: 'Старший', tone: 'neutral' },
  LEAD: { label: 'Ведущий', tone: 'brand' },
})

export const EMPLOYEE_STATUSES = map({
  ACTIVE: { label: 'Работает', tone: 'ok' },
  ON_LEAVE: { label: 'В отпуске', tone: 'warn' },
  LEFT: { label: 'Ушёл', tone: 'neutral' },
})

export const ONE_ON_ONE_STATUSES = map({
  PLANNED: { label: 'Запланирована', tone: 'brand' },
  COMPLETED: { label: 'Состоялась', tone: 'ok' },
  CANCELLED: { label: 'Отменена', tone: 'neutral' },
  MISSED: { label: 'Пропущена', tone: 'danger' },
})

export const SEGMENTS = map({
  RETAIN_PRIORITY: { label: 'Удерживать в приоритете', tone: 'danger' },
  SUPPORT_TALK: { label: 'Разговор и поддержка', tone: 'warn' },
  SUPPORT_PLAN: { label: 'План поддержки', tone: 'warn' },
  REWARD: { label: 'Поощрить', tone: 'ok' },
  WATCH: { label: 'Наблюдать', tone: 'neutral' },
  NONE: { label: 'Без рекомендации', tone: 'neutral' },
  DATA_NEEDED: { label: 'Дополнить данные', tone: 'brand' },
})

export const FEATURES = map({
  salary_ratio: { label: 'Оклад относительно грейда', tone: 'neutral' },
  workload_index: { label: 'Нагрузка', tone: 'neutral' },
  kpi_score: { label: 'KPI за месяц', tone: 'neutral' },
  tenure_months: { label: 'Стаж', tone: 'neutral' },
  satisfaction: { label: 'Удовлетворённость', tone: 'neutral' },
  missed_1on1_ratio: { label: 'Пропущенные 1:1', tone: 'neutral' },
  overtime_ratio: { label: 'Переработки', tone: 'neutral' },
})

export const REWARD_LEVELS = map({
  S: { label: 'S — 5 %', tone: 'neutral' },
  M: { label: 'M — 10 %', tone: 'brand' },
  L: { label: 'L — 15 %', tone: 'ai' },
})

/** Алгоритмы оценки риска (ТЗ 9.3, FR-RSK-3). */
export const ALGORITHMS = map({
  LOGREG: { label: 'Логистическая регрессия', tone: 'brand' },
  RANDOM_FOREST: { label: 'Случайный лес', tone: 'brand' },
  GRADIENT_BOOSTING: { label: 'Градиентный бустинг', tone: 'brand' },
  RULES: { label: 'Правила (без обучения)', tone: 'neutral' },
})

/** Причина пересчёта (FR-RSK-2). */
export const TRIGGERS = map({
  NIGHTLY: { label: 'Ночной пересчёт', tone: 'neutral' },
  EVENT: { label: 'По событию', tone: 'neutral' },
  MANUAL: { label: 'Вручную', tone: 'neutral' },
  SETTINGS: { label: 'После смены настроек', tone: 'neutral' },
  IMPORT: { label: 'После импорта', tone: 'neutral' },
})

/** Происхождение данных обучения модели (BR-RISK-6). */
export const DATA_ORIGINS = map({
  SYNTHETIC: { label: 'Синтетические данные обучения', tone: 'warn' },
  REAL: { label: 'Реальные данные обучения', tone: 'ok' },
})

/** Журнал действия (FR-ACT-12). */
export const ACTION_EVENTS: Record<string, string> = {
  CREATED: 'Создано',
  AUTO_APPROVED: 'Утверждено автоматически',
  APPROVED: 'Утверждено',
  SELF_APPROVED: 'Самоутверждение владельца',
  REJECTED: 'Отклонено',
  CANCELLED: 'Отменено',
  DONE: 'Выполнено',
  DUPLICATE_FORCED: 'Создано повторно с обоснованием',
  SLA_REMINDER: 'Напоминание о согласовании',
  SLA_ESCALATION: 'Эскалация владельцу',
  SLA_OVERDUE: 'Просрочен срок действия',
  FOLLOWUP_SAVED: 'Сохранена последующая оценка',
}

/** Порядок уровней риска в KPI-полосе и фильтрах. */
export const RISK_LEVEL_ORDER = ['HIGH', 'MEDIUM', 'LOW', 'NONE'] as const

/** Порядок признаков модели (ТЗ 5.1) — фиксирован. */
export const FEATURE_ORDER = Object.keys(FEATURES)

export const IMPORT_ENTITIES = map({
  employees: { label: 'Сотрудники', tone: 'neutral' },
  tasks: { label: 'Задачи', tone: 'neutral' },
  time_entries: { label: 'Часы', tone: 'neutral' },
  absences: { label: 'Отсутствия', tone: 'neutral' },
})

export const AUDIT_EVENTS: Record<string, string> = {
  AUTH_LOGIN: 'Вход в систему',
  AUTH_LOGIN_FAILED: 'Неудачная попытка входа',
  AUTH_LOGOUT: 'Выход',
  AUTH_PASSWORD_CHANGED: 'Пароль изменён',
  AUTH_PASSWORD_RESET: 'Пароль сброшен',
  USER_INVITED: 'Приглашение пользователя',
  USER_ACTIVATED: 'Активация пользователя',
  USER_BLOCKED: 'Пользователь заблокирован',
  USER_UNBLOCKED: 'Пользователь разблокирован',
  USER_ROLE_CHANGED: 'Смена роли',
  EMPLOYEE_CREATED: 'Сотрудник создан',
  EMPLOYEE_UPDATED: 'Сотрудник изменён',
  EMPLOYEE_MANAGER_CHANGED: 'Смена руководителя',
  EMPLOYEE_EXIT_RECORDED: 'Зафиксирован уход',
  SETTINGS_CHANGED: 'Изменение настроек',
  MODEL_SELECTED: 'Выбран алгоритм риска',
  RISK_RECALCULATED: 'Пересчёт риска',
  IMPORT_COMPLETED: 'Импорт завершён',
  ACTION_CREATED: 'Действие создано',
  ACTION_STATUS_CHANGED: 'Статус действия изменён',
  ACTION_SELF_APPROVED: 'Самоутверждение',
  BUDGET_CHANGED: 'Изменение бюджета',
  SALARY_VIEWED: 'Просмотр оклада',
}

export const NOTIFICATION_TYPES: Record<string, string> = {
  ACTION_TO_APPROVE: 'Действие на согласовании',
  ACTION_APPROVED: 'Действие утверждено',
  ACTION_REJECTED: 'Действие отклонено',
  ACTION_OVERDUE: 'Действие просрочено',
  ACTION_SLA_ESCALATION: 'Требуется решение владельца',
  ACTION_DONE: 'Действие выполнено',
  PULSE_ROUND_OPENED: 'Открыт пульс-опрос',
  PULSE_REMINDER: 'Напоминание о пульсе',
  ONE_ON_ONE_SCHEDULED: 'Назначена встреча 1:1',
  ONE_ON_ONE_REMINDER: 'Напоминание о встрече 1:1',
  ONE_ON_ONE_MISSED: 'Встреча 1:1 пропущена',
  RATING_REQUIRED: 'Нужна оценка за месяц',
  IMPORT_FINISHED: 'Импорт завершён',
  BUDGET_EXCEEDED: 'Превышение бюджета',
  INVITATION_CREATED: 'Создано приглашение',
}

export const ABSENCE_TYPES = map({
  VACATION: { label: 'Отпуск', tone: 'brand' },
  SICK: { label: 'Больничный', tone: 'warn' },
  OTHER: { label: 'Прочее', tone: 'neutral' },
})

export const TIME_SOURCES = map({
  MANUAL: { label: 'Вручную', tone: 'neutral' },
  IMPORT: { label: 'Импорт', tone: 'neutral' },
  TASK: { label: 'По задаче', tone: 'brand' },
})

export const USER_STATUSES = map({
  ACTIVE: { label: 'Активен', tone: 'ok' },
  INVITED: { label: 'Приглашён', tone: 'brand' },
  BLOCKED: { label: 'Заблокирован', tone: 'danger' },
})

export const TASK_EVENT_TYPES: Record<string, string> = {
  CREATED: 'Задача создана',
  STATUS_CHANGED: 'Смена статуса',
  REOPENED: 'Задача переоткрыта',
  ASSIGNEE_CHANGED: 'Смена исполнителя',
  ESTIMATE_CHANGED: 'Изменена оценка трудозатрат',
  DUE_CHANGED: 'Изменён срок',
  ARCHIVED: 'Задача в архиве',
  UPDATED: 'Поля задачи изменены',
}

/**
 * Подсказки к признакам модели (ТЗ 5.1): что означает значение и где взять данные,
 * если признак не рассчитан по факту (FR-RSK-6, UX-9).
 */
export const FEATURE_GUIDE: Record<string, { hint: string; source: string; link?: string; permission?: string }> = {
  salary_ratio: {
    hint: 'Оклад относительно среднего по грейду',
    source: 'Карточка сотрудника',
    link: '/people',
    permission: 'salary.read',
  },
  workload_index: {
    hint: 'Остаток часов по открытым задачам к ёмкости на 14 дней',
    source: 'Задачи проекта',
    link: '/projects',
    permission: 'project.read',
  },
  kpi_score: {
    hint: 'KPI за последний полный месяц, 0–100',
    source: 'Завершённые задачи и оценка руководителя',
    link: '/ratings',
    permission: 'rating.write',
  },
  tenure_months: { hint: 'Полных месяцев с даты приёма', source: 'Дата приёма в карточке' },
  satisfaction: {
    hint: 'Средняя оценка пульс-опроса за 90 дней',
    source: 'Пульс-опрос',
    link: '/surveys',
    permission: 'survey.take',
  },
  missed_1on1_ratio: {
    hint: 'Доля пропущенных встреч 1:1 за 90 дней',
    source: 'Встречи 1:1',
    link: '/one-on-ones',
    permission: 'oneonone.read',
  },
  overtime_ratio: {
    hint: 'Часы сверх нормы за 30 дней к ёмкости',
    source: 'Учёт часов',
    link: '/time',
    permission: 'timeentry.write',
  },
}

export function meta(dictionary: Record<string, Meta>, code: string | null | undefined): Meta {
  if (!code) return { label: '—', tone: 'neutral' }
  return dictionary[code] ?? { label: code, tone: 'neutral' }
}

/** Человеческая подпись по коду; неизвестный код не показывается (UX-8). */
export function labelOf(
  dictionary: Record<string, Meta>,
  code: string | null | undefined,
  fallback = '—',
): string {
  if (!code) return fallback
  return dictionary[code]?.label ?? fallback
}

export function money(amount: string | number | null | undefined, currency = 'KGS'): string {
  if (amount === null || amount === undefined || amount === '') return '—'
  const numeric = typeof amount === 'number' ? amount : Number(amount)
  if (Number.isNaN(numeric)) return '—'
  return `${numeric.toLocaleString('ru-RU', { minimumFractionDigits: 0, maximumFractionDigits: 2 })} ${currency}`
}

export function number(value: number | null | undefined, digits = 0): string {
  if (value === null || value === undefined) return '—'
  return value.toLocaleString('ru-RU', { minimumFractionDigits: digits, maximumFractionDigits: digits })
}

/** Доля 0..1 → «12 %». Пустое значение — прочерк, а не ноль: ноль означает измеренный ноль. */
export function percent(ratio: number | null | undefined, digits = 0): string {
  if (ratio === null || ratio === undefined || Number.isNaN(ratio)) return '—'
  return `${number(ratio * 100, digits)} %`
}

/** Вклад фактора в пунктах шкалы (ТЗ 5.6): «+12,3 п.п.», «−4,0 п.п.». */
export function signedPp(value: number | null | undefined, digits = 1): string {
  if (value === null || value === undefined || Number.isNaN(value)) return '—'
  const formatted = number(Math.abs(value), digits)
  if (value === 0) return '0 п.п.'
  return `${value > 0 ? '+' : '−'}${formatted} п.п.`
}

export function plural(count: number, one: string, few: string, many: string): string {
  const rules = new Intl.PluralRules('ru-RU')
  const form = rules.select(count)
  if (form === 'one') return one
  if (form === 'few') return few
  return many
}

export function formatDate(value: string | null | undefined, withTime = false): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '—'
  return date.toLocaleDateString('ru-RU', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    ...(withTime ? { hour: '2-digit', minute: '2-digit' } : {}),
  })
}

export function relativeDays(value: string | null | undefined): string {
  if (!value) return '—'
  const date = new Date(value)
  const diff = Math.round((date.getTime() - Date.now()) / 86_400_000)
  if (diff === 0) return 'сегодня'
  if (diff === 1) return 'завтра'
  if (diff === -1) return 'вчера'
  if (diff < 0) return `${Math.abs(diff)} дн. назад`
  return `через ${diff} дн.`
}
