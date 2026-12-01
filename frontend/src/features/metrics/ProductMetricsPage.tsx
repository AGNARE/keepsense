import { useMemo } from 'react'
import { ApiError } from '@/api/client'
import { useProductMetrics } from '@/api/hooks'
import type { MetricDto } from '@/api/types'
import {
  Badge,
  Card,
  EmptyState,
  ErrorState,
  PageHeader,
  Progress,
  Segmented,
  Skeleton,
  Stat,
} from '@/design/ui'
import { ROLES, formatDate, labelOf, number, percent, plural } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import { addDaysIso, todayIso } from '@/shared/dates'
import { enumParam, useUrlState } from '@/shared/url'
import styles from './MetricsPage.module.css'

/** Окна периода: `7`, `30`, `90` дней (или произвольные даты в URL). */
const PERIODS = ['7', '30', '90'] as const

const DAU = 'MET-PROD-1'
const FUNNEL = 'MET-PROD-4'
const PULSE = 'MET-PROD-5'
const COVERAGE = 'MET-PROD-6'
const RECOMMENDATIONS = 'MET-PROD-7'
const CLICKS = 'MET-PROD-8'

/** Подписи служебных ключей `details`. Неизвестные ключи не показываем, чтобы не светить коды (UX-8). */
const DETAIL_LABELS: Record<string, string> = {
  dau: 'DAU',
  wau: 'WAU',
  byRole: 'По ролям',
  organizations: 'Организаций',
  withAction: 'С хотя бы одним действием',
  actions: 'Действий',
  organizationCreatedAt: 'Организация создана',
  firstActionAt: 'Первое действие',
  hours: 'Часов от создания',
  high: 'Сотрудников с высоким уровнем',
  highWithAction: 'Из них с активным действием',
  actionsTotal: 'Всего действий',
  actionsDone: 'Выполнено действий',
  actionsClosedWithOutcomeRate: 'Доля закрытых с итогом',
  rounds: 'Раундов пульса',
  responded: 'Ответили',
  invited: 'Приглашены',
  responseRate: 'Доля ответивших',
  employees: 'Сотрудников',
  withCoverage: 'С достаточным покрытием',
  averageCoverage: 'Среднее покрытие',
  minCoverage: 'Порог покрытия',
  suggestions: 'Рекомендаций',
  used: 'Создано действий из рекомендации',
  scenarios: 'Сценариев',
  clicks: 'Кликов',
  median: 'Медиана',
  average: 'Среднее',
  total: 'Всего',
  done: 'Выполнено',
  events: 'Событий',
  users: 'Пользователей',
}

const RATIO_KEYS = new Set(['actionsClosedWithOutcomeRate', 'responseRate', 'averageCoverage'])

/**
 * UX-MT-1 / D-101: продуктовые метрики. Все блоки строятся из `GET /metrics/product?from&to`;
 * если сервер не отдаёт метрику или значение пустое — показываем «—», а не выдуманное число.
 */
export function ProductMetricsPage() {
  const { params, update } = useUrlState()
  const period = enumParam(params, 'period', PERIODS, '30')
  const to = params.get('to') || todayIso()
  const from = params.get('from') || addDaysIso(to, -(Number(period) - 1))
  const request = useMemo(() => ({ from, to }), [from, to])
  const metrics = useProductMetrics(request)

  const list = metrics.data?.metrics ?? []
  const byId = useMemo(() => new Map(list.map((metric) => [metric.id, metric])), [list])
  const known = new Set([DAU, FUNNEL, PULSE, COVERAGE, RECOMMENDATIONS, CLICKS])
  const other = list.filter((metric) => !known.has(metric.id))
  const unavailable = metrics.isError && metrics.error instanceof ApiError && metrics.error.status === 404

  const dau = byId.get(DAU)
  const funnel = byId.get(FUNNEL)
  const pulse = byId.get(PULSE)
  const coverage = byId.get(COVERAGE)
  const recommendation = byId.get(RECOMMENDATIONS)
  const clicks = byId.get(CLICKS)

  const kpi = [
    { label: 'DAU сегодня', metric: dau, value: detailNumber(dau, 'dau'), suffix: 'польз.' },
    { label: 'WAU за неделю', metric: dau, value: detailNumber(dau, 'wau'), suffix: 'польз.' },
    { label: 'Отклик на пульс', metric: pulse, value: metricRatio(pulse), percent: true, hint: metricNote(pulse) },
    { label: 'Покрытие данными', metric: coverage, value: metricRatio(coverage), percent: true, hint: metricNote(coverage) },
    { label: 'Воронка цикла', metric: funnel, value: metricRatio(funnel), percent: true, hint: metricNote(funnel) },
    {
      label: 'Медиана кликов',
      metric: clicks,
      value: typeof clicks?.value === 'number' ? number(clicks.value, 1) : '—',
      suffix: 'кликов',
      hint: 'По шагам сценариев S1–S8',
    },
  ]

  return (
    <div className={styles.page}>
      <PageHeader
        title="Продуктовые метрики"
        subtitle="Как используется KeepSense: активность, отклик на пульс, покрытие данными, использование рекомендаций и длина сценариев."
        crumbs={[
          { label: 'Главная', to: '/' },
          { label: 'Метрики', to: '/metrics' },
          { label: 'Продукт' },
        ]}
        badge={<Badge tone="outline">{`${from} — ${to}`}</Badge>}
        actions={
          <Segmented
            label="Период"
            items={PERIODS.map((value) => ({ id: value, label: `${value} дн.` }))}
            value={period}
            onChange={(value) => update({ period: value === '30' ? null : value, from: null, to: null })}
          />
        }
      />

      <Card title="Период">
        <div className={styles.filters}>
          <label className={styles.filter}>
            <span className={styles.filterLabel}>С даты</span>
            <input
              className="ks-input"
              type="date"
              value={from}
              max={to}
              aria-label="Начало периода"
              onChange={(event) => update({ from: event.target.value || null, period: null })}
            />
          </label>
          <label className={styles.filter}>
            <span className={styles.filterLabel}>По дату</span>
            <input
              className="ks-input"
              type="date"
              value={to}
              min={from}
              aria-label="Конец периода"
              onChange={(event) => update({ to: event.target.value || null, period: null })}
            />
          </label>
          <span className="ks-xs" style={{ marginBottom: 8 }}>
            Данные считаются в часовом поясе организации. Окно по умолчанию — 30 дней.
          </span>
        </div>
      </Card>

      {metrics.isLoading ? (
        <div className="ks-col" style={{ gap: 14 }} aria-busy>
          <div className={styles.kpiRow}>
            {Array.from({ length: 6 }).map((_, index) => (
              <Skeleton key={index} height={82} />
            ))}
          </div>
          <Skeleton height={180} />
          <Skeleton height={140} />
        </div>
      ) : unavailable ? (
        <Card>
          <EmptyState
            icon="∿"
            title="Метрики недоступны"
            description="Сервер пока не отдаёт продуктовые метрики. Как только модуль аналитики будет включён, здесь появятся значения — без демонстрационных чисел."
          />
        </Card>
      ) : metrics.isError ? (
        <Card>
          <ErrorState
            title="Не удалось загрузить метрики"
            message={errorText(metrics.error)}
            onRetry={() => void metrics.refetch()}
          />
        </Card>
      ) : list.length === 0 ? (
        <Card>
          <EmptyState
            icon="∿"
            title="Пока нет данных"
            description="Событий ещё не было: клиентская аналитика начнёт наполнять метрики по мере работы в системе."
          />
        </Card>
      ) : (
        <>
          <div className={styles.kpiRow}>
            {kpi.map((item) => (
              <Stat
                key={item.label}
                label={item.label}
                value={
                  item.value === null || item.value === undefined
                    ? '—'
                    : item.percent
                      ? percent(item.value)
                      : `${item.value}${item.suffix ? ` ${item.suffix}` : ''}`
                }
                hint={item.hint ?? undefined}
                tone={
                  item.metric?.value === null || item.metric?.value === undefined
                    ? 'neutral'
                    : item.percent && (item.value ?? 0) < 0.4
                      ? 'warn'
                      : 'neutral'
                }
              />
            ))}
          </div>

          <div className={styles.twoColumns}>
            <Card
              title="DAU/WAU по ролям"
              actions={<span className="ks-xs">уникальные пользователи за день и неделю</span>}
            >
              {dau ? (
                <div className="ks-col" style={{ gap: 12 }}>
                  <div className={styles.byRole}>
                    {detailRoles(dau).length === 0 ? (
                      <p className={styles.empty}>Событий за период не было — разбивка по ролям пуста.</p>
                    ) : (
                      detailRoles(dau).map((row) => (
                        <div key={row.role} className={styles.byRoleRow}>
                          <span>{labelOf(ROLES, row.role, 'Пользователи')}</span>
                          <span className={styles.value}>{number(row.count)}</span>
                        </div>
                      ))
                    )}
                  </div>
                  <Details metric={dau} skip={['byRole']} />
                  {metricNote(dau) ? <p className={styles.trendNote}>{metricNote(dau)}</p> : null}
                </div>
              ) : (
                <p className={styles.empty}>Метрика не пришла от сервера.</p>
              )}
            </Card>

            <Card title="Воронка цикла" actions={<span className="ks-xs">от сигнала до решения</span>}>
              {funnel ? (
                <div className="ks-col" style={{ gap: 12 }}>
                  <div className={styles.kpiRow}>
                    <Stat
                      label="Доля HIGH с действием"
                      value={metricRatio(funnel) === null ? '—' : percent(metricRatio(funnel))}
                      hint={detailLabel(funnel, 'highWithAction')}
                    />
                  </div>
                  <Details metric={funnel} />
                  {metricNote(funnel) ? <p className={styles.trendNote}>{metricNote(funnel)}</p> : null}
                </div>
              ) : (
                <p className={styles.empty}>Метрика не пришла от сервера.</p>
              )}
            </Card>

            <Card title="Отклик на пульс">
              {pulse ? (
                <div className="ks-col" style={{ gap: 12 }}>
                  <div className="ks-row" style={{ justifyContent: 'space-between', gap: 10 }}>
                    <span className="ks-sm">Ответившие / приглашённые</span>
                    <span className={styles.value}>{percent(metricRatio(pulse))}</span>
                  </div>
                  <Progress
                    value={(metricRatio(pulse) ?? 0) * 100}
                    label={`Отклик на пульс: ${percent(metricRatio(pulse))}`}
                    valueText={percent(metricRatio(pulse))}
                    tone={(metricRatio(pulse) ?? 0) >= 0.6 ? 'ok' : 'warn'}
                  />
                  <Details metric={pulse} />
                  {metricNote(pulse) ? <p className={styles.trendNote}>{metricNote(pulse)}</p> : null}
                </div>
              ) : (
                <p className={styles.empty}>Метрика не пришла от сервера.</p>
              )}
            </Card>

            <Card title="Покрытие данными" actions={<span className="ks-xs">доля сотрудников с достаточным покрытием</span>}>
              {coverage ? (
                <div className="ks-col" style={{ gap: 12 }}>
                  <div className="ks-row" style={{ justifyContent: 'space-between', gap: 10 }}>
                    <span className="ks-sm">Достаточное покрытие</span>
                    <span className={styles.value}>{percent(metricRatio(coverage))}</span>
                  </div>
                  <Progress
                    value={(metricRatio(coverage) ?? 0) * 100}
                    label={`Покрытие данными: ${percent(metricRatio(coverage))}`}
                    valueText={percent(metricRatio(coverage))}
                    tone={(metricRatio(coverage) ?? 0) >= 0.7 ? 'ok' : 'warn'}
                  />
                  <Details metric={coverage} />
                  {metricNote(coverage) ? <p className={styles.trendNote}>{metricNote(coverage)}</p> : null}
                </div>
              ) : (
                <p className={styles.empty}>Метрика не пришла от сервера.</p>
              )}
            </Card>
          </div>

          <div className={styles.twoColumns}>
            <Card title="Использование рекомендаций">
              {recommendation ? (
                <div className="ks-col" style={{ gap: 10 }}>
                  <span className={styles.value}>{formatMetricValue(recommendation)}</span>
                  <Details metric={recommendation} />
                  {metricNote(recommendation) ? <p className={styles.trendNote}>{metricNote(recommendation)}</p> : null}
                </div>
              ) : (
                <p className={styles.empty}>Метрика не пришла от сервера.</p>
              )}
            </Card>

            <Card title="Медиана кликов по сценариям" actions={<span className="ks-xs">правило трёх кликов (UX-1)</span>}>
              {clicks ? (
                <div className="ks-col" style={{ gap: 10 }}>
                  <span className={styles.value}>{formatMetricValue(clicks)}</span>
                  <Details metric={clicks} />
                  {metricNote(clicks) ? <p className={styles.trendNote}>{metricNote(clicks)}</p> : null}
                </div>
              ) : (
                <p className={styles.empty}>Метрика не пришла от сервера.</p>
              )}
            </Card>
          </div>

          {other.length > 0 ? (
            <Card title="Прочие метрики" actions={<span className="ks-xs">по фактическому ответу сервера</span>}>
              <div className="ks-table-wrap">
                <table className="ks-table ks-table--compact" aria-label="Прочие продуктовые метрики">
                  <thead>
                    <tr>
                      <th scope="col">Метрика</th>
                      <th scope="col">Значение</th>
                      <th scope="col">Пояснение</th>
                    </tr>
                  </thead>
                  <tbody>
                    {other.map((metric) => (
                      <tr key={metric.id}>
                        <td>{metric.title}</td>
                        <td className={styles.value}>{formatMetricValue(metric)}</td>
                        <td className="ks-xs">{metricNote(metric) ?? '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </Card>
          ) : null}

          <p className="ks-xs" style={{ margin: 0 }}>
            Период: {formatDate(from)} — {formatDate(to)}. Метрик в ответе: {list.length}{' '}
            {plural(list.length, 'блок', 'блока', 'блоков')}. «—» означает, что значения нет; ноль — измеренный ноль.
          </p>
        </>
      )}
    </div>
  )
}

/* -------------------------------- Помощники -------------------------------- */

function metricRatio(metric: MetricDto | undefined): number | null {
  if (!metric) return null
  return typeof metric.value === 'number' ? metric.value : null
}

function metricNote(metric: MetricDto | undefined): string | null {
  return metric?.note ?? null
}

function detailNumber(metric: MetricDto | undefined, key: string): number | null {
  const value = metric?.details?.[key]
  return typeof value === 'number' ? value : null
}

function detailLabel(metric: MetricDto | undefined, key: string): string | undefined {
  const value = metric?.details?.[key]
  return typeof value === 'number' ? `${DETAIL_LABELS[key] ?? 'Показатель'}: ${number(value)}` : undefined
}

function detailRoles(metric: MetricDto | undefined): { role: string; count: number }[] {
  const raw = metric?.details?.byRole
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return []
  return Object.entries(raw as Record<string, unknown>)
    .filter(([, count]) => typeof count === 'number')
    .map(([role, count]) => ({ role, count: count as number }))
}

function formatMetricValue(metric: MetricDto): string {
  const value = metric.value
  if (value === null || value === undefined || value === '') return '—'
  if (typeof value !== 'number') {
    if (typeof value === 'string') return value
    return '—'
  }
  if (metric.unit === 'доля') return percent(value)
  if (metric.unit === 'ч') return `${number(value, 1)} ч`
  if (Number.isInteger(value)) return number(value)
  return number(value, 2)
}

function formatDetail(value: unknown, ratio: boolean): string | null {
  if (value === null || value === undefined) return null
  if (typeof value === 'number') return ratio ? percent(value) : number(value, Number.isInteger(value) ? 0 : 2)
  if (typeof value === 'boolean') return value ? 'Да' : 'Нет'
  if (typeof value === 'string') {
    const date = Date.parse(value)
    if (!Number.isNaN(date) && /^\d{4}-\d{2}-\d{2}T/.test(value)) return formatDate(value, true)
    return value
  }
  return null
}

/** Пары «подпись — значение» из `details`; неизвестные ключи и объекты пропускаются (UX-8). */
function Details({ metric, skip = [] }: { metric: MetricDto; skip?: string[] }) {
  const rows = Object.entries(metric.details ?? {})
    .filter(([key]) => !skip.includes(key) && DETAIL_LABELS[key])
    .map(([key, value]) => ({
      key,
      label: DETAIL_LABELS[key] as string,
      value: formatDetail(value, RATIO_KEYS.has(key)),
    }))
    .filter((row): row is { key: string; label: string; value: string } => row.value !== null)

  if (rows.length === 0) return null
  return (
    <dl className={styles.detailGrid}>
      {rows.map((row) => (
        <div key={row.key} style={{ display: 'contents' }}>
          <dt className={styles.detailTerm}>{row.label}</dt>
          <dd className="ks-nums" style={{ margin: 0 }}>
            {row.value}
          </dd>
        </div>
      ))}
    </dl>
  )
}
