import { Link } from 'react-router-dom'
import { useAuth } from '@/app/auth'
import type { SignalSnapshotView } from '@/api/types'
import { Badge, Card, Skeleton } from '@/design/ui'
import { FEATURES, FEATURE_GUIDE, meta, plural } from '@/shared/enums'
import { formatDateRu } from '@/shared/dates'
import styles from './SignalTiles.module.css'

const FEATURE_ORDER = Object.keys(FEATURES)
const MIN_COVERAGE = 4

/** Плитки семи признаков модели и покрытие данных (FR-RSK-6, ТЗ 5.1, UX-EM-2). */
export function SignalTiles({
  signal,
  variant = 'full',
}: {
  signal: SignalSnapshotView
  /** `tiles` — только плитки: карточка риска показывает покрытие и чек-лист сама, без дублей. */
  variant?: 'full' | 'tiles'
}) {
  const measuredCount = FEATURE_ORDER.filter((feature) => isMeasured(signal, feature)).length
  const coverage = Number.isFinite(signal.coverage) ? signal.coverage : measuredCount

  return (
    <div className="ks-col" style={{ gap: 14 }}>
      <Card
        title="Сигналы внимания"
        actions={<span className="ks-xs">Расчёт на {formatDateRu(signal.computedAt, 'd MMM yyyy, HH:mm')}</span>}
      >
        <div className={styles.tiles}>
          {FEATURE_ORDER.map((feature) => (
            <SignalTile key={feature} code={feature} value={signal.features[feature]} measured={isMeasured(signal, feature)} />
          ))}
        </div>
      </Card>

      {variant === 'full' ? (
        <>
          <Card title="Покрытие данных">
            <div className="ks-row" style={{ justifyContent: 'space-between', gap: 12, flexWrap: 'wrap' }}>
              <div className="ks-col" style={{ gap: 4 }}>
                <span className="ks-h2 ks-nums">
                  {coverage} из {FEATURE_ORDER.length} {plural(FEATURE_ORDER.length, 'признака', 'признаков', 'признаков')}
                </span>
                <span className="ks-xs">
                  Покрытие — сколько признаков рассчитано по факту, а не по значению по умолчанию. Порог достаточности —{' '}
                  {MIN_COVERAGE} из {FEATURE_ORDER.length}.
                </span>
              </div>
              {coverage >= MIN_COVERAGE ? (
                <Badge tone="ok">Достаточно данных для оценки</Badge>
              ) : (
                <Badge tone="warn">Мало данных</Badge>
              )}
            </div>
            <div
              className={styles.coverage}
              role="progressbar"
              aria-label="Покрытие данных"
              aria-valuemin={0}
              aria-valuemax={FEATURE_ORDER.length}
              aria-valuenow={coverage}
              aria-valuetext={`${coverage} из ${FEATURE_ORDER.length} признаков`}
            >
              <span
                className={styles.coverageFill}
                style={{ width: `${Math.min(100, (coverage / FEATURE_ORDER.length) * 100)}%` }}
              />
            </div>
          </Card>

          {coverage < MIN_COVERAGE ? <InsufficientData signal={signal} /> : null}
        </>
      ) : null}
    </div>
  )
}

function SignalTile({ code, value, measured }: { code: string; value: number | undefined; measured: boolean }) {
  const guide = FEATURE_GUIDE[code]
  return (
    <div className={styles.tile}>
      <div className="ks-row" style={{ justifyContent: 'space-between', gap: 6 }}>
        <span className={styles.tileLabel}>{meta(FEATURES, code).label}</span>
        <Badge tone={measured ? 'ok' : 'neutral'} title={measured ? 'Рассчитано по факту' : 'Значение по умолчанию'}>
          {measured ? 'факт' : 'по умолч.'}
        </Badge>
      </div>
      <div className={`${styles.tileValue} ks-nums`}>{formatFeatureValue(code, value)}</div>
      <div className={styles.tileHint}>{guide?.hint ?? 'Признак модели'}</div>
    </div>
  )
}

function InsufficientData({ signal }: { signal: SignalSnapshotView }) {
  const { has } = useAuth()
  const missing = FEATURE_ORDER.filter((feature) => !isMeasured(signal, feature))
  return (
    <Card title="Недостаточно данных" className={styles.gapCard}>
      <p className="ks-sm ks-muted" style={{ marginBottom: 10 }}>
        Оценка показывается как «Нет оценки», пока не рассчитано минимум {MIN_COVERAGE} признака из {FEATURE_ORDER.length}.
        Это нормально для новых сотрудников — данные появятся по мере работы в системе.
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
                <span style={{ fontWeight: 600 }}>{meta(FEATURES, feature).label}</span>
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
    </Card>
  )
}

export function SignalsSkeleton() {
  return (
    <div className="ks-col" style={{ gap: 12 }} aria-busy>
      <div className="ks-row" style={{ flexWrap: 'wrap', gap: 12 }}>
        {FEATURE_ORDER.map((feature) => (
          <Skeleton key={feature} height={104} width={188} />
        ))}
      </div>
      <Skeleton height={80} />
    </div>
  )
}

function isMeasured(signal: SignalSnapshotView, feature: string): boolean {
  const flag = signal.measured?.[feature]
  if (typeof flag === 'boolean') return flag
  return feature === 'tenure_months'
}

export function formatFeatureValue(feature: string, value: number | undefined): string {
  if (value === undefined || value === null || Number.isNaN(value)) return '—'
  switch (feature) {
    case 'salary_ratio':
      return `×${value.toFixed(2)}`
    case 'workload_index':
      return `×${value.toFixed(2)}`
    case 'kpi_score':
      return `${Math.round(value)} / 100`
    case 'tenure_months':
      return `${Math.round(value)} мес.`
    default:
      return `${Math.round(value * 100)} %`
  }
}
