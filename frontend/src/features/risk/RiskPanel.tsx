import { Link } from 'react-router-dom'
import type { ReactNode } from 'react'
import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { ApiError } from '@/api/client'
import { Can, useAuth } from '@/app/auth'
import { useEmployeeRecommendation, useRecalculate, useRiskCard } from '@/api/hooks'
import type { RiskFactor, RiskView } from '@/api/types'
import {
  AiBadge,
  Badge,
  Banner,
  Button,
  Card,
  EmptyState,
  EnumBadge,
  ErrorState,
  LinkButton,
  Progress,
  Skeleton,
  Trend,
  useToast,
} from '@/design/ui'
import {
  ALGORITHMS,
  DATA_ORIGINS,
  FEATURES,
  FEATURE_GUIDE,
  FEATURE_ORDER,
  RISK_LEVELS,
  REWARD_LEVELS,
  SEGMENTS,
  TRIGGERS,
  formatDate,
  labelOf,
  meta,
  number,
  signedPp,
} from '@/shared/enums'
import { formatDateRu } from '@/shared/dates'
import { errorText } from '@/shared/errors'
import { SignalTiles, formatFeatureValue } from '@/features/people/SignalTiles'
import styles from './RiskPanel.module.css'

const MIN_COVERAGE = 4

/**
 * UX-EM-2 / FR-RSK-5: блок риска на вкладке «Сигналы». Балл всегда рядом с покрытием, алгоритмом и
 * объяснением (BR-RISK-5, UX-7), при `NONE` — чек-лист данных (FR-RSK-6).
 */
export function RiskPanel({ employeeId }: { employeeId: string }) {
  const { has } = useAuth()
  const toast = useToast()
  const risk = useRiskCard(employeeId)
  const recommendation = useEmployeeRecommendation(has('reco.read') ? employeeId : undefined)
  const recalc = useRecalculate(employeeId)

  if (risk.isLoading) return <RiskPanelSkeleton />

  if (risk.isError) {
    const notFound = risk.error instanceof ApiError && risk.error.status === 404
    if (notFound) {
      return (
        <EmptyState
          icon="◉"
          title="Оценка ещё не рассчитана"
          description="Снимок риска появляется после пересчёта: ночью или после изменений в задачах, часах и оценках. Пока данных нет, сигналы можно посмотреть ниже."
          action={
            has('risk.recalculate') ? (
              <Button
                size="sm"
                loading={recalc.isPending}
                onClick={() =>
                  recalc.mutate(undefined, {
                    onSuccess: () => toast.push('Пересчёт запущен', 'success'),
                    onError: (error) => toast.push(errorText(error), 'error'),
                  })
                }
              >
                Пересчитать сейчас
              </Button>
            ) : null
          }
        />
      )
    }
    return (
      <ErrorState
        title="Не удалось загрузить оценку риска"
        message={errorText(risk.error)}
        onRetry={() => void risk.refetch()}
      />
    )
  }

  const snapshot = risk.data?.snapshot
  if (!snapshot) return null

  const coverage = Number.isFinite(snapshot.coverage) ? snapshot.coverage : 0
  const lowCoverage = snapshot.level === 'NONE' || coverage < MIN_COVERAGE
  const up = snapshot.factors.filter((factor) => factor.direction === 'UP')
  const down = snapshot.factors.filter((factor) => factor.direction === 'DOWN')

  const points = (risk.data?.history ?? [])
    .filter((item): item is RiskView & { score: number } => item.score !== null)
    .slice()
    .sort((left, right) => left.computedAt.localeCompare(right.computedAt))
    .map((item) => ({
      label: formatDateRu(item.computedAt, 'd MMM'),
      full: formatDateRu(item.computedAt, 'd MMM yyyy'),
      score: item.score,
    }))

  return (
    <div className={styles.stack}>
      <Card
        title={
          <span className="ks-row" style={{ gap: 8 }}>
            Уровень внимания <AiBadge />
          </span>
        }
        actions={
          <span className="ks-wrap">
            <EnumBadge dictionary={RISK_LEVELS} code={snapshot.level} />
            {snapshot.source === 'FALLBACK' ? (
              <Badge tone="warn" title="ML-сервис недоступен, применены локальные правила">
                упрощённый расчёт
              </Badge>
            ) : null}
          </span>
        }
      >
        <div className={styles.summary}>
          <div className={styles.scoreBlock}>
            <span className="ks-micro">Балл риска</span>
            <span className={styles.score} aria-label={snapshot.score === null ? 'Балл не рассчитан' : `Балл ${snapshot.score} из 100`}>
              {snapshot.score === null ? '—' : number(snapshot.score)}
            </span>
            <span className="ks-row" style={{ gap: 8, flexWrap: 'wrap' }}>
              <span className="ks-xs">из 100</span>
              <Trend value={snapshot.trend30} positiveIsGood={false} label="Изменение балла за 30 дней" />
              <span className="ks-xs">за 30 дней</span>
            </span>
            {snapshot.score === null ? (
              <span className="ks-xs">Балл скрыт: данных меньше порога — смотрите чек-лист ниже.</span>
            ) : null}
          </div>

          <dl className={styles.meta}>
            <MetaRow
              label="Покрытие данных"
              value={
                <div className={styles.coverage}>
                  <span className="ks-xs ks-nums">
                    {coverage} из {FEATURE_ORDER.length}
                  </span>
                  <Progress
                    value={coverage}
                    max={FEATURE_ORDER.length}
                    label={`Покрытие данных: ${coverage} из ${FEATURE_ORDER.length}`}
                    tone={coverage >= MIN_COVERAGE ? 'ok' : 'warn'}
                    height={5}
                  />
                </div>
              }
            />
            <MetaRow
              label="Алгоритм"
              value={
                <span className="ks-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                  <EnumBadge dictionary={ALGORITHMS} code={snapshot.algorithm} fallback="не указан" />
                  <span className="ks-xs">{snapshot.modelVersion ? `модель ${snapshot.modelVersion}` : 'версия не указана'}</span>
                </span>
              }
            />
            <MetaRow
              label="Данные обучения"
              value={<EnumBadge dictionary={DATA_ORIGINS} code={snapshot.dataOrigin} fallback="не указано" />}
            />
            <MetaRow
              label="Источник"
              value={
                snapshot.source === 'FALLBACK' ? (
                  <Badge tone="warn">локальные правила</Badge>
                ) : (
                  <Badge tone="ok">ML-модель</Badge>
                )
              }
            />
            <MetaRow
              label="Причина пересчёта"
              value={<EnumBadge dictionary={TRIGGERS} code={snapshot.trigger} fallback="—" />}
            />
            <MetaRow label="Рассчитано" value={<span className="ks-nums">{formatDate(snapshot.computedAt, true)}</span>} />
          </dl>
        </div>

        {snapshot.source === 'FALLBACK' ? (
          <Banner tone="warn" title="Расчёт выполнен упрощённым способом (ML недоступен)">
            Балл посчитан локальными правилами. Он сопоставим сам с собой во времени, но может отличаться от расчёта
            моделью — после восстановления ML оценка пересчитается.
          </Banner>
        ) : null}

        <div className={styles.actions}>
          <LinkButton to={`/risk/simulate?employee=${employeeId}`} variant="outline" size="sm">
            Что если
          </LinkButton>
          {has('risk.recalculate') ? (
            <Button
              variant="outline"
              size="sm"
              loading={recalc.isPending}
              onClick={() =>
                recalc.mutate(undefined, {
                  onSuccess: () => toast.push('Пересчёт запущен', 'success'),
                  onError: (error) => toast.push(errorText(error), 'error'),
                })
              }
            >
              Пересчитать
            </Button>
          ) : null}
          <Can permission="action.propose">
            <LinkButton to={`/actions/new?employee=${employeeId}`} size="sm">
              Предложить действие
            </LinkButton>
          </Can>
          <Can permission="oneonone.manage">
            <LinkButton to={`/one-on-ones?employee=${employeeId}`} variant="outline" size="sm">
              Назначить 1:1
            </LinkButton>
          </Can>
        </div>
      </Card>

      {points.length >= 2 ? (
        <Card
          title="История балла"
          actions={<span className="ks-xs">{points.length} точек · 30 дней</span>}
        >
          <div
            className={styles.chart}
            role="img"
            aria-label={`История балла риска: ${points.length} точек, от ${points[0]?.score} до ${points[points.length - 1]?.score} из 100`}
          >
            <ResponsiveContainer width="100%" height={190}>
              <LineChart data={points} margin={{ top: 8, right: 8, left: 0, bottom: 0 }}>
                <CartesianGrid stroke="var(--line)" strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="label"
                  tick={{ fontSize: 11, fill: 'var(--ink-soft)' }}
                  tickLine={false}
                  axisLine={false}
                  minTickGap={26}
                />
                <YAxis
                  domain={[0, 100]}
                  width={44}
                  tick={{ fontSize: 11, fill: 'var(--ink-soft)' }}
                  tickLine={false}
                  axisLine={false}
                />
                <Tooltip
                  contentStyle={{
                    background: 'var(--surface)',
                    border: '1px solid var(--line)',
                    borderRadius: 10,
                    fontSize: 12,
                  }}
                  labelStyle={{ color: 'var(--ink-muted)' }}
                />
                <Line
                  type="monotone"
                  dataKey="score"
                  name="Балл"
                  stroke="var(--brand)"
                  strokeWidth={2}
                  dot={false}
                  activeDot={{ r: 4 }}
                  isAnimationActive={false}
                />
              </LineChart>
            </ResponsiveContainer>
          </div>
          <p className="ks-xs">Каждая точка — сохранённый снимок. Провал графика не означает уход: это динамика оценки.</p>
        </Card>
      ) : null}

      <SignalTiles
        variant="tiles"
        signal={{
          employeeId,
          computedAt: snapshot.computedAt,
          features: snapshot.features,
          measured: snapshot.measured ?? {},
          coverage,
        }}
      />

      <Card title="Что влияет на оценку" actions={<span className="ks-xs">вклад в пунктах шкалы</span>}>
        <div className={styles.factors}>
          <FactorGroup
            title="Что повышает"
            tone="danger"
            empty="Факторов, повышающих оценку, нет"
            items={up}
          />
          <FactorGroup
            title="Что снижает"
            tone="ok"
            empty="Факторов, снижающих оценку, нет"
            items={down}
          />
        </div>
        <p className="ks-xs" style={{ marginTop: 10 }}>
          Вклад указан в пунктах шкалы относительно базового уровня признака. Это ориентир модели, а не точная
          арифметика: вклады разных признаков не суммируются.
        </p>
      </Card>

      {lowCoverage ? <GapsCard snapshot={snapshot} coverage={coverage} /> : null}

      <Can permission="reco.read">
        <Card
          title={
            <span className="ks-row" style={{ gap: 8 }}>
              Рекомендация <AiBadge />
            </span>
          }
          actions={
            recommendation.data ? (
              <EnumBadge dictionary={SEGMENTS} code={recommendation.data.segment} />
            ) : null
          }
        >
          {recommendation.isLoading ? (
            <div className="ks-col" style={{ gap: 8 }} aria-busy>
              <Skeleton height={14} />
              <Skeleton height={14} width="85%" />
            </div>
          ) : recommendation.isError ? (
            <p className="ks-xs">
              Рекомендация не рассчитана: {errorText(recommendation.error)}. Она обновляется вместе с оценкой риска.
            </p>
          ) : recommendation.data ? (
            <div className="ks-col" style={{ gap: 10 }}>
              {recommendation.data.title ? (
                <strong style={{ fontSize: 13.5 }}>{recommendation.data.title}</strong>
              ) : null}
              <p className="ks-sm">{recommendation.data.text}</p>
              <div className="ks-wrap">
                {recommendation.data.suggestedActions.map((action) => (
                  <Badge key={action} tone="outline">
                    {action}
                  </Badge>
                ))}
                {recommendation.data.suggestedRewardLevel ? (
                  <Badge tone={meta(REWARD_LEVELS, recommendation.data.suggestedRewardLevel).tone}>
                    Предлагаемый уровень: {meta(REWARD_LEVELS, recommendation.data.suggestedRewardLevel).label}
                  </Badge>
                ) : null}
              </div>
              <div className="ks-row" style={{ gap: 18, flexWrap: 'wrap' }}>
                <span className="ks-xs">
                  KPI:{' '}
                  {recommendation.data.kpi === null || recommendation.data.kpi === undefined
                    ? '—'
                    : number(recommendation.data.kpi, 0)}
                </span>
                <span className="ks-xs">
                  Балл риска:{' '}
                  {recommendation.data.riskScore === null || recommendation.data.riskScore === undefined
                    ? '—'
                    : number(recommendation.data.riskScore, 0)}
                </span>
              </div>
              <span className="ks-xs">
                Рекомендация — предложение по правилам «риск × KPI». Решение принимает человек; формулировки не
                используются для наказания.
              </span>
            </div>
          ) : null}
        </Card>
      </Can>
    </div>
  )
}

function MetaRow({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className={styles.metaRow}>
      <dt>{label}</dt>
      <dd>{value}</dd>
    </div>
  )
}

function FactorGroup({
  title,
  tone,
  empty,
  items,
}: {
  title: string
  tone: 'danger' | 'ok'
  empty: string
  items: RiskFactor[]
}) {
  return (
    <div className={styles.factorGroup}>
      <div className="ks-row" style={{ gap: 8 }}>
        <span className={styles.factorDot} data-tone={tone} aria-hidden />
        <strong style={{ fontSize: 13 }}>{title}</strong>
      </div>
      {items.length === 0 ? (
        <span className="ks-xs">{empty}</span>
      ) : (
        <ul className={styles.factorList}>
          {items.map((factor) => (
            <li key={`${factor.feature}-${factor.direction}`} className={styles.factorItem}>
              <span className={styles.factorName}>{labelOf(FEATURES, factor.feature, 'Признак модели')}</span>
              <span className="ks-xs ks-nums">
                {formatFeatureValue(factor.feature, factor.value)} · база {formatFeatureValue(factor.feature, factor.baseline)}
              </span>
              <span className={styles.factorValue} data-tone={tone}>
                {signedPp(factor.contributionPp)}
              </span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function GapsCard({ snapshot, coverage }: { snapshot: RiskView; coverage: number }) {
  const { has } = useAuth()
  const measured = snapshot.measured ?? {}
  const missing = FEATURE_ORDER.filter((feature) => measured[feature] === false)

  const quickLinks = [
    { label: 'Ввести часы', to: '/time', permission: 'timeentry.write' },
    { label: 'Оценить за месяц', to: '/ratings', permission: 'rating.write' },
    { label: 'Пульс-опрос', to: '/surveys', permission: 'survey.take' },
    { label: 'Импорт CSV', to: '/system/import', permission: 'import.run' },
  ].filter((item) => has(item.permission))

  return (
    <Card title="Недостаточно данных" className={styles.gapCard}>
      <p className="ks-sm ks-muted" style={{ marginBottom: 10 }}>
        Рассчитано {coverage} из {FEATURE_ORDER.length} признаков — это ниже порога {MIN_COVERAGE} из{' '}
        {FEATURE_ORDER.length}. Пока данных мало, уровень показывается как «Нет оценки», а балл не выводится: так оценка
        не вводит в заблуждение. Это нормально для новых сотрудников.
      </p>
      <ul className={styles.checklist}>
        {missing.map((feature) => {
          const guide = FEATURE_GUIDE[feature]
          const canFill = !guide?.permission || has(guide.permission)
          return (
            <li key={feature}>
              <span className={styles.checkMark} aria-hidden>
                ○
              </span>
              <span className="ks-col" style={{ gap: 1, flex: 1, minWidth: 0 }}>
                <span style={{ fontWeight: 600 }}>{labelOf(FEATURES, feature, 'Признак модели')}</span>
                <span className="ks-xs">
                  {guide?.hint ?? 'Признак модели'} · источник: {guide?.source ?? 'данные организации'}
                </span>
              </span>
              {guide?.link && canFill ? (
                <Link to={guide.link} className="ks-xs">
                  Заполнить
                </Link>
              ) : null}
            </li>
          )
        })}
      </ul>
      {quickLinks.length ? (
        <div className="ks-wrap" style={{ marginTop: 12 }}>
          {quickLinks.map((item) => (
            <LinkButton key={item.to} to={item.to} variant="outline" size="sm">
              {item.label}
            </LinkButton>
          ))}
        </div>
      ) : null}
    </Card>
  )
}

export function RiskPanelSkeleton() {
  return (
    <div className="ks-col" style={{ gap: 14 }} aria-busy>
      <Skeleton height={168} />
      <Skeleton height={190} />
      <div className="ks-row" style={{ flexWrap: 'wrap', gap: 12 }}>
        {FEATURE_ORDER.map((feature) => (
          <Skeleton key={feature} height={104} width={188} />
        ))}
      </div>
    </div>
  )
}
