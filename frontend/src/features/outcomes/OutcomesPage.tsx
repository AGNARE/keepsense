import { useMemo } from 'react'
import { Link } from 'react-router-dom'
import { ApiError } from '@/api/client'
import { useAuth } from '@/app/auth'
import { useOutcomes } from '@/api/hooks'
import type { OutcomeGroup, OutcomeTypeStat } from '@/api/types'
import {
  Badge,
  Banner,
  Card,
  EmptyState,
  ErrorState,
  LinkButton,
  PageHeader,
  Progress,
  Segmented,
  Skeleton,
  Stat,
  Trend,
} from '@/design/ui'
import { ACTION_TYPES, formatDate, labelOf, money, number, percent, plural } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import { enumParam, useUrlState } from '@/shared/url'
import styles from './OutcomesPage.module.css'

const PERIODS = ['3', '6', '12'] as const

/** Стабильные пустые ссылки: useMemo по ним не должен пересчитываться каждый рендер. */
const EMPTY_TYPES: OutcomeTypeStat[] = []
const EMPTY_GROUPS: OutcomeGroup[] = []

/** UX-OW-3 / FR-OUT-3: результаты мер. Блоки рисуются по фактическому ответу сервера. */
export function OutcomesPage() {
  const { me } = useAuth()
  const { params, update } = useUrlState()
  const periodParam = enumParam(params, 'period', PERIODS, '6')
  const periodMonths = Number(periodParam)
  const outcomes = useOutcomes(periodMonths)

  const data = outcomes.data
  const byType = data?.byType ?? EMPTY_TYPES
  const comparison = data?.comparison ?? EMPTY_GROUPS
  const costs = data?.costs ?? null
  const quality = data?.modelQuality ?? null
  const currency = costs?.currency ?? me?.organization.currency ?? 'KGS'
  const unavailable = outcomes.isError && outcomes.error instanceof ApiError && outcomes.error.status === 404

  const dynamics = useMemo(() => weightedDelta(byType, 'avgRiskDelta30', 'avgRiskDelta60', 'avgRiskDelta90'), [byType])
  const hasDynamics = dynamics.some((value) => value !== null)
  const hasAnyData = byType.length > 0 || comparison.some((group) => group.size > 0) || Boolean(costs) || Boolean(quality?.exits)

  return (
    <div className={styles.page}>
      <PageHeader
        title="Результаты мер"
        subtitle="Что сработало, как менялся уровень внимания и что происходит с людьми после меры. Это корреляция, а не доказательство причинности."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Метрики', to: '/metrics' }, { label: 'Результаты мер' }]}
        badge={
          <Badge tone="outline">
            {`за ${periodMonths} ${plural(periodMonths, 'месяц', 'месяца', 'месяцев')}`}
          </Badge>
        }
        actions={
          <Segmented
            label="Период"
            items={[
              { id: '3', label: '3 мес.' },
              { id: '6', label: '6 мес.' },
              { id: '12', label: '12 мес.' },
            ]}
            value={periodParam}
            onChange={(value) => update({ period: value })}
          />
        }
      />

      {data?.disclaimer ? (
        <Banner tone="brand" title="Корреляция, не причинность">
          {disclaimerBody(data.disclaimer)}
        </Banner>
      ) : (
        <Banner tone="neutral" title="Корреляция, не причинность">
          Группы различаются исходным уровнем внимания, KPI и условиями работы. Разница в удержании не доказывает
          эффект меры — смотрите на размеры групп.
        </Banner>
      )}

      {outcomes.isLoading ? (
        <div className="ks-col" style={{ gap: 14 }} aria-busy>
          <Skeleton height={180} />
          <Skeleton height={140} />
          <Skeleton height={160} />
        </div>
      ) : unavailable ? (
        <Card>
          <EmptyState
            icon="↺"
            title="Раздел в разработке"
            description="Сервер пока не отдаёт сводку результатов. Как только модуль будет включён, здесь появятся эффективность по типам, группы сравнения и качество модели — без демонстрационных чисел."
            action={
              <LinkButton to="/" variant="outline" size="sm">
                Вернуться в «Мою очередь»
              </LinkButton>
            }
          />
        </Card>
      ) : outcomes.isError ? (
        <Card>
          <ErrorState
            title="Не удалось загрузить результаты"
            message={errorText(outcomes.error)}
            onRetry={() => void outcomes.refetch()}
          />
        </Card>
      ) : !hasAnyData ? (
        <Card>
          <EmptyState
            icon="↺"
            title="Пока нет данных для оценки"
            description="Результаты появляются, когда есть закрытые действия с итогом и хотя бы один снимок риска через 30 дней после выполнения. Загляните позже или начните с радара рисков."
            action={
              <LinkButton to="/actions" variant="outline" size="sm">
                Открыть действия
              </LinkButton>
            }
          />
        </Card>
      ) : (
        <>
          {byType.length > 0 ? (
            <Card
              title="Эффективность по типам"
              actions={<span className="ks-xs">доля «Сработало» среди выполненных</span>}
            >
              <div className={styles.typeList}>
                {byType.map((row) => (
                  <TypeRow key={`${row.type}-${row.measureTypeCode ?? 'all'}`} row={row} currency={currency} />
                ))}
              </div>
              <div className={styles.legend}>
                <LegendItem className={styles.segEffective} label="Сработало" />
                <LegendItem className={styles.segPartial} label="Частично" />
                <LegendItem className={styles.segNot} label="Не сработало" />
                <LegendItem className={styles.segUnknown} label="Без оценки" />
              </div>
            </Card>
          ) : null}

          <Card
            title="Динамика уровня внимания"
            actions={<span className="ks-xs">среднее изменение балла после выполнения</span>}
          >
            {hasDynamics ? (
              <div className={styles.kpiRow}>
                {(['30', '60', '90'] as const).map((days, index) => {
                  const value = dynamics[index]
                  return (
                    <Stat
                      key={days}
                      label={`Через ${days} дней`}
                      value={<Trend value={value} positiveIsGood={false} digits={1} suffix=" п.п." />}
                      hint={
                        value === null
                          ? 'Нет наблюдений'
                          : value < 0
                            ? 'Балл снизился — это благоприятное направление'
                            : 'Балл вырос — стоит разобрать причину'
                      }
                      tone={value === null ? 'neutral' : value < 0 ? 'ok' : 'warn'}
                    />
                  )
                })}
              </div>
            ) : (
              <p className="ks-xs">
                Динамика появится, когда после выполнения пройдёт 30 дней и сохранится последующий снимок риска.
              </p>
            )}
            {byType.some((row) => row.avgRiskDelta90 !== null && row.avgRiskDelta90 !== undefined) ? (
              <div className="ks-table-wrap" style={{ marginTop: 12 }}>
                <table className="ks-table ks-table--compact" aria-label="Динамика риска по типам мер">
                  <thead>
                    <tr>
                      <th scope="col">Тип</th>
                      <th scope="col" className="ks-table__num">
                        30 дней
                      </th>
                      <th scope="col" className="ks-table__num">
                        60 дней
                      </th>
                      <th scope="col" className="ks-table__num">
                        90 дней
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {byType.map((row) => (
                      <tr key={`delta-${row.type}-${row.measureTypeCode ?? 'all'}`}>
                        <td>{typeLabel(row)}</td>
                        <td className="ks-table__num">
                          <Trend value={row.avgRiskDelta30} positiveIsGood={false} digits={1} suffix=" п.п." />
                        </td>
                        <td className="ks-table__num">
                          <Trend value={row.avgRiskDelta60} positiveIsGood={false} digits={1} suffix=" п.п." />
                        </td>
                        <td className="ks-table__num">
                          <Trend value={row.avgRiskDelta90} positiveIsGood={false} digits={1} suffix=" п.п." />
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : null}
          </Card>

          {comparison.length > 0 ? (
            <Card
              title="Группы сравнения"
              actions={<span className="ks-xs">размеры групп указаны рядом с долями</span>}
            >
              <div className={styles.groups}>
                {comparison.map((group) => (
                  <GroupCard key={group.group} group={group} />
                ))}
              </div>
              <p className="ks-xs" style={{ marginTop: 10 }}>
                «Получили меру» — сотрудники с действием за период; «Был высокий уровень внимания без действия» —
                сотрудники с HIGH и без действия. Наблюдение за 6 и 12 месяцев после опорной даты.
              </p>
            </Card>
          ) : null}

          <div className={styles.twoColumns}>
            {costs ? (
              <Card title="Затраты" actions={<span className="ks-xs">по бюджету за период</span>}>
                <div className={styles.kpiRow}>
                  <Stat label="Лимит" value={money(costs.limit, currency)} />
                  <Stat label="Зарезервировано" value={money(costs.reserved, currency)} />
                  <Stat label="Израсходовано" value={money(costs.spent, currency)} />
                  <Stat
                    label="Остаток"
                    value={money(costs.remaining, currency)}
                    tone={Number(costs.remaining) < 0 ? 'danger' : 'ok'}
                  />
                </div>
                <div style={{ marginTop: 12 }}>
                  <Progress
                    value={Math.max(0, Number(costs.limit) - Number(costs.remaining))}
                    max={Number(costs.limit) || 1}
                    label="Использование бюджета за период"
                    valueText={`${money(costs.spent, currency)} из ${money(costs.limit, currency)}`}
                    tone={Number(costs.remaining) < 0 ? 'danger' : 'brand'}
                  />
                </div>
                <p className="ks-xs" style={{ marginTop: 8 }}>
                  Затраты считаются по выполненным премиям. <Link to="/system/budget">Бюджет мотивации</Link>
                </p>
              </Card>
            ) : null}

            {quality ? (
              <Card title="Качество модели" actions={<Badge tone="ai">оценка</Badge>}>
                <div className={styles.kpiRow}>
                  <Stat label="Уходов за период" value={number(quality.exits)} hint="Фиксации ухода HR" />
                  <Stat
                    label="Ушли с уровнем HIGH за 90 дней"
                    value={percent(quality.highBeforeExitRate)}
                    hint={`${number(quality.exitsWithHigh90d)} из ${number(quality.exits)} уходов`}
                    tone={
                      quality.highBeforeExitRate === null || quality.highBeforeExitRate === undefined
                        ? 'neutral'
                        : quality.highBeforeExitRate >= 0.5
                          ? 'warn'
                          : 'ok'
                    }
                  />
                  <Stat
                    label="Действий с оценкой через 90 дней"
                    value={number(quality.actionsWithFollowup)}
                    hint="Есть последующий снимок"
                  />
                  <Stat
                    label="Среднее изменение через 90 дней"
                    value={<Trend value={quality.avgRiskDelta90} positiveIsGood={false} digits={1} suffix=" п.п." />}
                    hint="По действиям с наблюдением"
                  />
                </div>
                <p className="ks-xs" style={{ marginTop: 8 }}>
                  Доля ушедших с HIGH за 90 дней до ухода — индикатор чувствительности модели, а не качества человека.
                </p>
              </Card>
            ) : null}
          </div>
        </>
      )}

      {data?.generatedAt ? (
        <p className="ks-xs">Расчёт на {formatDate(data.generatedAt, true)}.</p>
      ) : null}
    </div>
  )
}

function TypeRow({ row, currency }: { row: OutcomeTypeStat; currency: string }) {
  const total = row.done || row.total || 1
  const segments = [
    { className: styles.segEffective, value: row.effective, label: 'Сработало' },
    { className: styles.segPartial, value: row.partial, label: 'Частично' },
    { className: styles.segNot, value: row.notEffective, label: 'Не сработало' },
    { className: styles.segUnknown, value: row.unknown, label: 'Без оценки' },
  ]
  return (
    <div className={styles.typeRow}>
      <div className={styles.typeHead}>
        <span className={styles.typeName}>{typeLabel(row)}</span>
        <span className="ks-xs ks-nums">
          {row.done} из {row.total} выполнено · доля «Сработало» {percent(row.effectiveRate)}
        </span>
      </div>
      <div
        className={styles.stack}
        role="img"
        aria-label={`${typeLabel(row)}: сработало ${row.effective}, частично ${row.partial}, не сработало ${row.notEffective}, без оценки ${row.unknown}`}
      >
        {segments.map((segment) => (
          <span
            key={segment.label}
            className={`${styles.segment} ${segment.className}`}
            style={{ flexGrow: Math.max(segment.value, 0) }}
            title={`${segment.label}: ${segment.value}`}
          />
        ))}
        {row.total === 0 ? <span className={`${styles.segment} ${styles.segEmpty}`} style={{ flexGrow: 1 }} /> : null}
      </div>
      <div className={styles.typeMeta}>
        <span className="ks-xs">
          Сработало {row.effective} · частично {row.partial} · не сработало {row.notEffective} · без оценки {row.unknown}
        </span>
        {row.cost && Number(row.cost) > 0 ? (
          <span className="ks-xs ks-nums">затраты {money(row.cost, currency)}</span>
        ) : null}
        {row.overBudget > 0 ? <Badge tone="warn">сверх бюджета: {row.overBudget}</Badge> : null}
      </div>
      <span className="ks-visually-hidden">Всего действий: {total}</span>
    </div>
  )
}

function GroupCard({ group }: { group: OutcomeGroup }) {
  return (
    <div className={styles.group}>
      <div className={styles.groupHead}>
        <strong style={{ fontSize: 13 }}>{group.title ?? group.group}</strong>
        <Badge tone="outline">
          {group.size} {plural(group.size, 'человек', 'человека', 'человек')}
        </Badge>
      </div>
      <div className="ks-col" style={{ gap: 8 }}>
        <div className="ks-col" style={{ gap: 3 }}>
          <span className="ks-xs">Остались через 6 месяцев — {percent(group.retention6m)}</span>
          <Progress
            value={(group.retention6m ?? 0) * 100}
            label={`Удержание через 6 месяцев: ${percent(group.retention6m)}`}
            tone="brand"
            height={7}
          />
        </div>
        <div className="ks-col" style={{ gap: 3 }}>
          <span className="ks-xs">Остались через 12 месяцев — {percent(group.retention12m)}</span>
          <Progress
            value={(group.retention12m ?? 0) * 100}
            label={`Удержание через 12 месяцев: ${percent(group.retention12m)}`}
            tone="ok"
            height={7}
          />
        </div>
        {group.size === 0 ? <span className="ks-xs">В этой группе пока нет сотрудников — сравнение не на чем строить.</span> : null}
      </div>
    </div>
  )
}

function LegendItem({ className, label }: { className: string; label: string }) {
  return (
    <span className={styles.legendItem}>
      <span className={`${styles.legendSwatch} ${className}`} aria-hidden />
      {label}
    </span>
  )
}

function typeLabel(row: OutcomeTypeStat): string {
  const base = row.typeTitle ?? labelOf(ACTION_TYPES, row.type, 'Действие')
  return row.measureTypeTitle ? `${base} · ${row.measureTypeTitle}` : base
}

/** Заголовок баннера уже говорит «корреляция, не причинность» — в тексте не дублируем. */
function disclaimerBody(text: string): string {
  const stripped = text.replace(/^Корреляция,\s*не причинность:\s*/i, '').trim()
  return stripped ? stripped.charAt(0).toUpperCase() + stripped.slice(1) : text
}

function weightedDelta(
  rows: OutcomeTypeStat[],
  key30: keyof OutcomeTypeStat,
  key60: keyof OutcomeTypeStat,
  key90: keyof OutcomeTypeStat,
): (number | null)[] {
  const keys = [key30, key60, key90]
  return keys.map((key) => {
    let sum = 0
    let weight = 0
    for (const row of rows) {
      const value = row[key]
      if (typeof value !== 'number') continue
      const w = row.done || row.total
      sum += value * w
      weight += w
    }
    return weight > 0 ? Math.round((sum / weight) * 10) / 10 : null
  })
}
