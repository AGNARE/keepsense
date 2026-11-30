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

export function meta(dictionary: Record<string, Meta>, code: string | null | undefined): Meta {
  if (!code) return { label: '—', tone: 'neutral' }
  return dictionary[code] ?? { label: code, tone: 'neutral' }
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
