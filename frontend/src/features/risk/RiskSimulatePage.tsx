import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { ApiError } from '@/api/client'
import { useAuth } from '@/app/auth'
import { useEmployees, useRiskCard, useRiskSimulation } from '@/api/hooks'
import type { RiskFactor, RiskView } from '@/api/types'
import {
  Badge,
  Banner,
  Button,
  Card,
  EmptyState,
  EnumBadge,
  ErrorState,
  LinkButton,
  PageHeader,
  Skeleton,
  Trend,
  useDebounced,
} from '@/design/ui'
import { FEATURES, FEATURE_GUIDE, RISK_LEVELS, labelOf, number, signedPp } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import { useUrlState } from '@/shared/url'
import styles from './RiskSimulatePage.module.css'

interface SliderConfig {
  key: string
  min: number
  max: number
  step: number
  format: (value: number) => string
}

/** Признаки, которыми управляет HR (FR-RSK-9). Стаж не ползунок: его нельзя «изменить» решением. */
const SLIDERS: SliderConfig[] = [
  { key: 'workload_index', min: 0, max: 2, step: 0.05, format: (value) => `×${value.toFixed(2)}` },
  { key: 'overtime_ratio', min: 0, max: 1, step: 0.01, format: (value) => `${Math.round(value * 100)} %` },
  { key: 'satisfaction', min: 0, max: 1, step: 0.01, format: (value) => `${Math.round(value * 100)} %` },
  { key: 'kpi_score', min: 0, max: 100, step: 1, format: (value) => `${Math.round(value)} из 100` },
  { key: 'salary_ratio', min: 0.3, max: 3, step: 0.05, format: (value) => `×${value.toFixed(2)}` },
  { key: 'missed_1on1_ratio', min: 0, max: 1, step: 0.01, format: (value) => `${Math.round(value * 100)} %` },
]

const DEFAULTS: Record<string, number> = {
  salary_ratio: 1,
  workload_index: 0.7,
  kpi_score: 60,
  satisfaction: 0.5,
  missed_1on1_ratio: 0,
  overtime_ratio: 0,
}

function initialValues(snapshot: RiskView): Record<string, number> {
  const result: Record<string, number> = {}
  for (const slider of SLIDERS) {
    const raw = snapshot.features[slider.key]
    const fallback = DEFAULTS[slider.key] ?? slider.min
    const value = typeof raw === 'number' && Number.isFinite(raw) ? raw : fallback
    result[slider.key] = Math.min(slider.max, Math.max(slider.min, value))
  }
  return result
}

/** UX-HR-3 / FR-RSK-9: «что если». Расчёт на сервере, дебаунс 300 мс, подпись «оценка направления». */
export function RiskSimulatePage() {
  const { params, update } = useUrlState()
  const { has } = useAuth()
  const employeeId = params.get('employee') ?? ''

  const risk = useRiskCard(employeeId || undefined)
  const employees = useEmployees({ size: 100, status: 'ACTIVE' }, !employeeId)

  const [values, setValues] = useState<Record<string, number> | null>(null)
  const [initial, setInitial] = useState<Record<string, number> | null>(null)

  useEffect(() => {
    const snapshot = risk.data?.snapshot
    if (!snapshot || values) return
    const next = initialValues(snapshot)
    setInitial(next)
    setValues(next)
  }, [risk.data, values])

  const debounced = useDebounced(values, 300)
  const changed = useMemo(() => {
    if (!values || !initial) return false
    return SLIDERS.some((slider) => Math.abs((values[slider.key] ?? 0) - (initial[slider.key] ?? 0)) > 1e-9)
  }, [values, initial])
  // Запрос уходит только при реальном изменении: стартовое состояние — это текущий балл, его не пересчитываем.
  const simulation = useRiskSimulation(employeeId || undefined, debounced, Boolean(values) && changed)

  const snapshot = risk.data?.snapshot
  const current = snapshot?.score ?? null
  const nextScore = simulation.data?.score ?? null
  const delta = current !== null && nextScore !== null ? nextScore - current : null

  const employeeOptions = useMemo(() => employees.data?.items ?? [], [employees.data])

  if (!employeeId) {
    return (
      <div className={styles.page}>
        <PageHeader
          title="Что если"
          subtitle="Оценка направления: как изменится балл, если поменять условия работы сотрудника. Снимок не сохраняется."
          crumbs={[{ label: 'Главная', to: '/' }, { label: 'Радар рисков', to: '/risk' }, { label: 'Что если' }]}
        />
        <Card title="Выберите сотрудника">
          {employees.isLoading ? (
            <Skeleton height={44} />
          ) : employeeOptions.length === 0 ? (
            <EmptyState
              icon="◉"
              title="Нет доступных сотрудников"
              description="Симулятор работает по сотруднику, у которого уже рассчитан уровень внимания."
              action={
                has('risk.read') ? (
                  <LinkButton to="/risk" variant="outline" size="sm">
                    Открыть радар
                  </LinkButton>
                ) : null
              }
            />
          ) : (
            <div className="ks-col" style={{ gap: 10 }}>
              <label className="ks-field__label" htmlFor="simulate-employee">
                Сотрудник
              </label>
              <select
                id="simulate-employee"
                className="ks-select"
                defaultValue=""
                onChange={(event) => update({ employee: event.target.value || null })}
              >
                <option value="">Выберите сотрудника</option>
                {employeeOptions.map((employee) => (
                  <option key={employee.id} value={employee.id}>
                    {employee.fullName}
                    {employee.position ? ` · ${employee.position}` : ''}
                  </option>
                ))}
              </select>
              <span className="ks-xs">
                Или откройте карточку сотрудника и нажмите «Что если» — значения признаков подставятся автоматически.
              </span>
            </div>
          )}
        </Card>
      </div>
    )
  }

  if (risk.isLoading) {
    return (
      <div className={styles.page} aria-busy>
        <Skeleton height={28} width={320} />
        <Skeleton height={16} width={460} />
        <Skeleton height={320} />
      </div>
    )
  }

  if (risk.isError) {
    const notFound = risk.error instanceof ApiError && risk.error.status === 404
    return (
      <div className={styles.page}>
        <PageHeader
          title="Что если"
          crumbs={[{ label: 'Главная', to: '/' }, { label: 'Радар рисков', to: '/risk' }, { label: 'Что если' }]}
        />
        {notFound ? (
          <EmptyState
            icon="◉"
            title="Оценка ещё не рассчитана"
            description="Симулятор опирается на текущий снимок риска. Дождитесь пересчёта — он запускается ночью и после изменений данных."
            action={
              <LinkButton to={`/people/${employeeId}?tab=signals`} variant="outline">
                Открыть карточку сотрудника
              </LinkButton>
            }
          />
        ) : (
          <ErrorState
            title="Не удалось загрузить оценку"
            message={errorText(risk.error)}
            onRetry={() => void risk.refetch()}
          />
        )}
      </div>
    )
  }

  if (!snapshot || !values) return null

  const levelChanged = simulation.data && simulation.data.level !== snapshot.level

  return (
    <div className={styles.page}>
      <PageHeader
        title="Что если"
        subtitle={
          <>
            {snapshot.score === null
              ? 'Текущий балл не рассчитан — сравнивать не с чем, но направление изменения видно.'
              : `Текущий балл — ${number(snapshot.score)} из 100. Меняйте признаки и смотрите, куда движется оценка.`}
          </>
        }
        crumbs={[
          { label: 'Главная', to: '/' },
          { label: 'Радар рисков', to: '/risk' },
          { label: 'Что если' },
        ]}
        actions={
          <LinkButton to={`/people/${employeeId}?tab=signals`} variant="outline" size="sm">
            Вернуться в карточку
          </LinkButton>
        }
        badge={
          <Badge tone="outline" title="Расчёт не сохраняется в историю">
            без сохранения снимка
          </Badge>
        }
      />

      <Banner tone="ai" title="Оценка направления, не прогноз">
        Балл считает та же модель на сервере, но по изменённым вами признакам. Это ориентир для разговора, а не
        предсказание ухода, и он не попадает в историю риска.
      </Banner>

      <div className={styles.grid}>
        <Card
          title="Признаки"
          actions={
            <Button
              variant="ghost"
              size="sm"
              onClick={() => {
                if (initial) setValues(initial)
              }}
              disabled={!initial}
            >
              Сбросить
            </Button>
          }
        >
          <div className={styles.sliders}>
            {SLIDERS.map((slider) => {
              const guide = FEATURE_GUIDE[slider.key]
              const value = values[slider.key] ?? DEFAULTS[slider.key] ?? slider.min
              return (
                <div key={slider.key} className={styles.sliderRow}>
                  <div className={styles.sliderHead}>
                    <label className={styles.sliderLabel} htmlFor={`sim-${slider.key}`}>
                      {labelOf(FEATURES, slider.key, 'Признак модели')}
                    </label>
                    <span className="ks-nums ks-sm" aria-hidden>
                      {slider.format(value)}
                    </span>
                  </div>
                  <input
                    id={`sim-${slider.key}`}
                    className="ks-range"
                    type="range"
                    min={slider.min}
                    max={slider.max}
                    step={slider.step}
                    value={value}
                    aria-valuetext={slider.format(value)}
                    onChange={(event) =>
                      setValues((currentValues) => ({
                        ...(currentValues ?? values),
                        [slider.key]: Number(event.target.value),
                      }))
                    }
                  />
                  {guide?.hint ? <span className="ks-xs">{guide.hint}</span> : null}
                </div>
              )
            })}
          </div>
        </Card>

        <div className={styles.resultColumn}>
          <Card
            title="Ориентировочный балл"
            actions={
              simulation.isFetching ? (
                <span className="ks-xs" role="status">
                  пересчитываем…
                </span>
              ) : null
            }
          >
            {simulation.isError ? (
              <ErrorState
                title="Не удалось рассчитать"
                message={errorText(simulation.error)}
                onRetry={() => void simulation.refetch()}
              />
            ) : (
              <div className="ks-col" style={{ gap: 12 }}>
                <div className={styles.compare}>
                  <div className={styles.compareCell}>
                    <span className="ks-micro">Сейчас</span>
                    <span className={styles.compareValue}>{current === null ? '—' : number(current)}</span>
                    <EnumBadge dictionary={RISK_LEVELS} code={snapshot.level} />
                  </div>
                  <span className={styles.arrow} aria-hidden>
                    →
                  </span>
                  <div className={styles.compareCell}>
                    <span className="ks-micro">При новых условиях</span>
                    <span className={styles.compareValue} aria-live="polite">
                      {nextScore === null ? '—' : number(nextScore)}
                    </span>
                    {simulation.data ? <EnumBadge dictionary={RISK_LEVELS} code={simulation.data.level} /> : null}
                  </div>
                  <div className={styles.compareCell}>
                    <span className="ks-micro">Дельта</span>
                    <Trend value={delta} positiveIsGood={false} label="Изменение балла к текущему" />
                    {levelChanged && simulation.data ? (
                      <span className="ks-xs">уровень изменится</span>
                    ) : (
                      <span className="ks-xs">уровень без изменений</span>
                    )}
                  </div>
                </div>

                <p className="ks-xs">
                  Оценка направления, не прогноз. Балл округлён и зависит от порогов организации: тот же балл может
                  попасть в другой уровень после смены порогов.
                </p>

                {!changed ? (
                  <p className="ks-xs">
                    Признаки пока не изменены — показан текущий балл. Сдвиньте ползунок, чтобы увидеть, куда движется
                    оценка.
                  </p>
                ) : null}

                {simulation.data?.factors?.length ? (
                  <div className="ks-col" style={{ gap: 6 }}>
                    <span className="ks-micro">Что влияет сильнее всего</span>
                    <ul className={styles.factorList}>
                      {simulation.data.factors.slice(0, 5).map((factor) => (
                        <FactorRow key={`${factor.feature}-${factor.direction}`} factor={factor} />
                      ))}
                    </ul>
                  </div>
                ) : null}

                <div className="ks-row" style={{ gap: 8, flexWrap: 'wrap' }}>
                  <LinkButton to={`/actions/new?employee=${employeeId}`} variant="outline" size="sm">
                    Предложить действие
                  </LinkButton>
                  <Link to={`/people/${employeeId}?tab=signals`} className="ks-xs">
                    Вернуться к сигналам
                  </Link>
                </div>
              </div>
            )}
          </Card>
        </div>
      </div>
    </div>
  )
}

function FactorRow({ factor }: { factor: RiskFactor }) {
  return (
    <li className={styles.factorItem}>
      <span className={styles.factorName}>{labelOf(FEATURES, factor.feature, 'Признак модели')}</span>
      <span className={`ks-xs ${styles.factorValue}`}>{signedPp(factor.contributionPp)}</span>
    </li>
  )
}
