import { useMemo } from 'react'
import { ApiError } from '@/api/client'
import { useAuth } from '@/app/auth'
import { useAudit, useUsers } from '@/api/hooks'
import type { AuditEntryDto } from '@/api/types'
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Pagination,
  TableSkeleton,
} from '@/design/ui'
import {
  ACTION_STATUSES,
  ACTION_TYPES,
  AUDIT_EVENTS,
  ROLES,
  formatDate,
  plural,
} from '@/shared/enums'
import { errorText } from '@/shared/errors'
import { intParam, useUrlState } from '@/shared/url'
import styles from './AuditPage.module.css'

/** Подписи ключей `details` в журнале. Неизвестные ключи не показываем (UX-8: никаких технических кодов). */
const DETAIL_LABELS: Record<string, string> = {
  key: 'Настройка',
  old: 'Было',
  new: 'Стало',
  entity: 'Сущность',
  fileName: 'Файл',
  created: 'Создано',
  updated: 'Обновлено',
  skipped: 'Пропущено',
  errors: 'Ошибок',
  status: 'Статус',
  type: 'Тип',
  role: 'Роль',
  amount: 'Сумма',
  currency: 'Валюта',
  reason: 'Причина',
  operation: 'Операция',
  route: 'Раздел',
  from: 'Было',
  to: 'Стало',
  accountBlocked: 'Учётная запись заблокирована',
  enabled: 'Включено',
  frequency: 'Периодичность',
  questions: 'Вопросов',
  email: 'E-mail',
  name: 'Название',
  employeeName: 'Сотрудник',
  managerId: 'Руководитель',
  departmentId: 'Подразделение',
  periodStart: 'Начало периода',
  periodEnd: 'Конец периода',
  budgetId: 'Бюджет',
  overBudget: 'Сверх бюджета',
  leftAt: 'Дата ухода',
  statusBefore: 'Было',
  statusAfter: 'Стало',
}

/** Подписи настроек для подзаголовка события: ключи вида `risk.lowThreshold` пользователю не показываем. */
const SETTING_LABELS: Record<string, string> = {
  'risk.lowThreshold': 'Низкий порог риска',
  'risk.highThreshold': 'Высокий порог риска',
  'risk.minCoverage': 'Порог покрытия данных',
  'risk.algorithm': 'Алгоритм оценки',
  'kpi.weightTime': 'Вес KPI «в срок»',
  'kpi.weightReopen': 'Вес KPI «без переоткрытий»',
  'kpi.weightRating': 'Вес оценки руководителя',
  'reco.kpiHigh': 'Порог KPI «высокий»',
  'reco.kpiMid': 'Порог KPI «средний»',
  'rewards.levelSPct': 'Уровень поощрения S',
  'rewards.levelMPct': 'Уровень поощрения M',
  'rewards.levelLPct': 'Уровень поощрения L',
  'rewards.maxBonusPct': 'Максимум премии за действие',
  'rewards.retentionMultiplier': 'Множитель удержания',
  'rewards.hrApprovalLimit': 'Лимит утверждения HR',
  'actions.slaReminderHours': 'Напоминание по SLA',
  'actions.slaEscalationBusinessDays': 'Эскалация по SLA',
  'surveys.minGroupSize': 'Минимальный размер группы пульса',
  'org.dataUsageNotice': 'Текст об использовании ответов',
}

/** UX-HR-10 / FR-AUD-2: один журнал с фильтрами. Все фильтры и страница — в URL (UX-4). */
export function AuditPage() {
  const { has } = useAuth()
  const { params, update } = useUrlState()

  const eventType = params.get('eventType') ?? ''
  const actorId = params.get('actorId') ?? ''
  const objectType = params.get('objectType') ?? ''
  const from = params.get('from') ?? ''
  const to = params.get('to') ?? ''
  const page = intParam(params, 'page', 0)
  const size = intParam(params, 'size', 25)

  const request = useMemo(
    () => ({
      eventType: eventType || undefined,
      actorId: actorId || undefined,
      objectType: objectType || undefined,
      from: from ? new Date(`${from}T00:00:00`).toISOString() : undefined,
      to: to ? new Date(`${to}T23:59:59`).toISOString() : undefined,
      page,
      size,
    }),
    [eventType, actorId, objectType, from, to, page, size],
  )

  const audit = useAudit(request)
  const users = useUsers()
  const canListUsers = has('user.manage')

  const rows = audit.data?.items ?? []
  const total = audit.data?.total ?? rows.length
  const hasFilters = Boolean(eventType || actorId || objectType || from || to)
  const unavailable = audit.isError && audit.error instanceof ApiError && audit.error.status === 404

  const actorOptions = useMemo(() => {
    const known = new Map<string, string>()
    if (canListUsers) {
      ;(users.data ?? []).forEach((user) => known.set(user.id, user.fullName))
    }
    rows.forEach((row) => {
      if (row.actorId && !known.has(row.actorId)) known.set(row.actorId, row.actorName ?? 'Пользователь')
    })
    return Array.from(known.entries()).map(([id, name]) => ({ id, name }))
  }, [canListUsers, users.data, rows])

  const resetFilters = () =>
    update({ eventType: null, actorId: null, objectType: null, from: null, to: null, page: null })

  return (
    <div className={styles.page}>
      <div className={styles.head}>
        <div className="ks-col" style={{ gap: 4 }}>
          <div className="ks-row" style={{ gap: 10, flexWrap: 'wrap' }}>
            <h2 className="ks-h1">Журнал аудита</h2>
            <Badge tone="outline">
              {total ? `${total} ${plural(total, 'запись', 'записи', 'записей')}` : 'Записей нет'}
            </Badge>
          </div>
          <p className="ks-sm ks-muted">
            Кто, что и когда изменил. Записи только добавляются: изменить или удалить их нельзя. Хранятся не менее
            трёх лет.
          </p>
        </div>
        {hasFilters ? (
          <Button variant="ghost" size="sm" onClick={resetFilters}>
            Сбросить фильтры
          </Button>
        ) : null}
      </div>

      <Card tight>
        <div className={styles.filters}>
          <label className={styles.filter}>
            <span className={styles.filterLabel}>Событие</span>
            <select
              className="ks-select"
              aria-label="Фильтр по событию"
              value={eventType}
              onChange={(event) => update({ eventType: event.target.value || null }, { resetPage: true })}
            >
              <option value="">Все события</option>
              {Object.entries(AUDIT_EVENTS).map(([code, label]) => (
                <option key={code} value={code}>
                  {label}
                </option>
              ))}
            </select>
          </label>

          <label className={styles.filter}>
            <span className={styles.filterLabel}>Пользователь</span>
            <select
              className="ks-select"
              aria-label="Фильтр по пользователю"
              value={actorId}
              onChange={(event) => update({ actorId: event.target.value || null }, { resetPage: true })}
            >
              <option value="">Все пользователи</option>
              {actorOptions.map((user) => (
                <option key={user.id} value={user.id}>
                  {user.name}
                </option>
              ))}
            </select>
          </label>

          <label className={styles.filter}>
            <span className={styles.filterLabel}>Объект</span>
            <select
              className="ks-select"
              aria-label="Фильтр по объекту"
              value={objectType}
              onChange={(event) => update({ objectType: event.target.value || null }, { resetPage: true })}
            >
              <option value="">Все объекты</option>
              {Object.entries(OBJECT_TYPE_LABELS).map(([code, label]) => (
                <option key={code} value={code}>
                  {label}
                </option>
              ))}
            </select>
          </label>

          <label className={styles.filter}>
            <span className={styles.filterLabel}>С даты</span>
            <input
              className="ks-input"
              type="date"
              aria-label="Начало периода"
              value={from}
              onChange={(event) => update({ from: event.target.value || null }, { resetPage: true })}
            />
          </label>

          <label className={styles.filter}>
            <span className={styles.filterLabel}>По дату</span>
            <input
              className="ks-input"
              type="date"
              aria-label="Конец периода"
              value={to}
              onChange={(event) => update({ to: event.target.value || null }, { resetPage: true })}
            />
          </label>
        </div>

        {audit.isLoading ? (
          <TableSkeleton rows={8} />
        ) : unavailable ? (
          <EmptyState
            icon="≡"
            title="Журнал пока недоступен"
            description="Сервер не отдаёт журнал аудита. Как только модуль будет включён, здесь появятся записи — без демонстрационных событий."
          />
        ) : audit.isError ? (
          <ErrorState
            title="Не удалось загрузить журнал"
            message={errorText(audit.error)}
            onRetry={() => void audit.refetch()}
          />
        ) : rows.length === 0 ? (
          hasFilters ? (
            <EmptyState
              icon="⌕"
              title="По фильтрам ничего не найдено"
              description="Под выбранные условия записей нет. Измените период или событие."
              action={
                <Button variant="outline" size="sm" onClick={resetFilters}>
                  Сбросить фильтры
                </Button>
              }
            />
          ) : (
            <EmptyState
              icon="≡"
              title="Журнал пока пуст"
              description="Записи появляются при входе, изменениях настроек, решениях по действиям и импортах."
            />
          )
        ) : (
          <div className="ks-table-wrap">
            <table className="ks-table ks-table--compact" aria-label="Журнал аудита">
              <caption className="ks-visually-hidden">
                Записи журнала: {rows.length} из {total}, страница {page + 1}
              </caption>
              <thead>
                <tr>
                  <th scope="col">Время</th>
                  <th scope="col">Событие</th>
                  <th scope="col">Пользователь</th>
                  <th scope="col">Объект</th>
                  <th scope="col">Детали</th>
                  <th scope="col">IP</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.id}>
                    <td className="ks-nums" style={{ whiteSpace: 'nowrap' }}>
                      {formatDate(row.at, true)}
                    </td>
                    <td>
                      <div className={styles.eventCell}>
                        <span className={styles.eventTitle}>{AUDIT_EVENTS[row.eventType] ?? 'Событие'}</span>
                        <span className={styles.eventMeta}>{eventMeta(row)}</span>
                      </div>
                    </td>
                    <td>{row.actorName ?? 'Система'}</td>
                    <td>
                      {row.objectType ? <span className="ks-xs">{OBJECT_TYPE_LABELS[row.objectType] ?? 'Объект'}</span> : '—'}
                    </td>
                    <td>
                      <Details entry={row} />
                    </td>
                    <td className={styles.mono}>{row.ip ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {!audit.isLoading && !audit.isError && !unavailable && total > 0 ? (
          <Pagination
            page={page}
            size={size}
            total={total}
            onPageChange={(next) => update({ page: next === 0 ? null : next })}
            onSizeChange={(next) => update({ size: next === 25 ? null : next, page: null })}
          />
        ) : null}
      </Card>

      <p className="ks-xs" style={{ margin: 0 }}>
        Записи неизменяемы: журнал только читается. Просмотры окладов фиксируются отдельно и попадают сюда же
        событием «Просмотр оклада».
      </p>
    </div>
  )
}

const OBJECT_TYPE_LABELS: Record<string, string> = {
  settings: 'Настройки',
  user: 'Пользователь',
  employee: 'Сотрудник',
  action: 'Действие',
  budget: 'Бюджет',
  import: 'Импорт',
  risk: 'Оценка риска',
  model: 'Модель',
  survey: 'Опрос',
  one_on_one: 'Встреча 1:1',
}

function eventMeta(row: AuditEntryDto): string {
  if (row.objectType === 'settings' && typeof row.details?.key === 'string') {
    return SETTING_LABELS[String(row.details.key)] ?? OBJECT_TYPE_LABELS.settings ?? ''
  }
  return OBJECT_TYPE_LABELS[row.objectType ?? ''] ?? ''
}

function Details({ entry }: { entry: AuditEntryDto }) {
  const rows = useMemo(() => formatDetails(entry.details), [entry.details])
  if (rows.length === 0) return <span className="ks-xs">—</span>
  return (
    <details className={styles.details}>
      <summary>Детали ({rows.length})</summary>
      <dl className={styles.detailsList}>
        {rows.map((row) => (
          <div key={row.label} style={{ display: 'contents' }}>
            <dt className={styles.detailsTerm}>{row.label}</dt>
            <dd className={styles.detailsValue}>{row.value}</dd>
          </div>
        ))}
      </dl>
    </details>
  )
}

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const CODE_RE = /^[A-Z][A-Z0-9_]{2,}$/
const ISO_RE = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/

/** Пары «подпись — значение»: без UUID, кодов перечислений и служебных ключей (UX-8). */
export function formatDetails(details: Record<string, unknown> | undefined): { label: string; value: string }[] {
  if (!details) return []
  const rows: { label: string; value: string }[] = []
  Object.entries(details).forEach(([key, raw]) => {
    const label = DETAIL_LABELS[key]
    if (!label) return
    const value = formatDetailValue(key, raw)
    if (value === null) return
    rows.push({ label, value })
  })
  return rows
}

function formatDetailValue(key: string, raw: unknown): string | null {
  if (raw === null || raw === undefined) return null
  if (typeof raw === 'boolean') return raw ? 'Да' : 'Нет'
  if (typeof raw === 'number') {
    return raw.toLocaleString('ru-RU', { maximumFractionDigits: 2 })
  }
  if (typeof raw !== 'string') return null
  if (UUID_RE.test(raw)) return null
  if (ISO_RE.test(raw)) return formatDate(raw, true)
  if (key === 'status') return enumLabel(ACTION_STATUSES, raw)
  if (key === 'type') return enumLabel(ACTION_TYPES, raw)
  if (key === 'role') return enumLabel(ROLES, raw)
  if (CODE_RE.test(raw)) return null
  if (raw.length > 240) return `${raw.slice(0, 240)}…`
  return raw
}

/** Подпись значения перечисления или `null`, если код неизвестен (тогда пара не показывается). */
function enumLabel(dictionary: Record<string, { label: string; tone: string }>, code: string): string | null {
  return dictionary[code]?.label ?? null
}
