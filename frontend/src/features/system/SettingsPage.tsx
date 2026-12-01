import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '@/app/auth'
import {
  useAddHoliday,
  useDeleteHoliday,
  useHolidays,
  useOrg,
  useRecalculate,
  useRiskJob,
  useSettings,
  useUpdateOrg,
  useUpdateSetting,
} from '@/api/hooks'
import type { HolidayDto, SettingsResponse } from '@/api/types'
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Progress,
  Skeleton,
  useToast,
} from '@/design/ui'
import { ALGORITHMS, formatDate, labelOf, money, number } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import { toIso } from '@/shared/dates'
import styles from './SettingsPage.module.css'

const DEFAULT_NOTICE =
  'Ответы используются для расчёта признака «удовлетворённость» и агрегированных показателей. ' +
  'Индивидуальные ответы не показываются руководителю в интерфейсе. Оценка не применяется для наказаний.'

/** Значения по умолчанию из ТЗ 16.7 и раздела 5 — подсказка рядом с полем (FR-SET-2). */
const DEFAULTS: Record<string, string | number> = {
  'risk.lowThreshold': 33,
  'risk.highThreshold': 66,
  'risk.minCoverage': 4,
  'risk.algorithm': 'LOGREG',
  'kpi.weightTime': 0.5,
  'kpi.weightReopen': 0.2,
  'kpi.weightRating': 0.3,
  'reco.kpiHigh': 75,
  'reco.kpiMid': 50,
  'rewards.levelSPct': 5,
  'rewards.levelMPct': 10,
  'rewards.levelLPct': 15,
  'rewards.maxBonusPct': 30,
  'rewards.retentionMultiplier': 1,
  'rewards.hrApprovalLimit': 20000,
  'actions.slaReminderHours': 48,
  'actions.slaEscalationBusinessDays': 5,
  'surveys.minGroupSize': 5,
  'org.dataUsageNotice': DEFAULT_NOTICE,
}

const CURRENCIES = ['KGS', 'KZT', 'UZS', 'RUB', 'USD']
const TIMEZONES = ['Asia/Bishkek', 'Asia/Almaty', 'Asia/Tashkent', 'Europe/Moscow', 'UTC']

const JOB_STATUS_LABELS: Record<string, string> = {
  QUEUED: 'В очереди',
  RUNNING: 'Выполняется',
  DONE: 'Готово',
  FAILED: 'Ошибка',
}

type Scalar = string | number | boolean

/** Значение настройки: плоская карта `values`, иначе — типизированная группа из ответа. */
function settingValue(settings: SettingsResponse, key: string): Scalar {
  const raw = settings.values?.[key]
  if (raw !== undefined && raw !== null && (typeof raw === 'string' || typeof raw === 'number' || typeof raw === 'boolean')) {
    return raw
  }
  switch (key) {
    case 'risk.lowThreshold':
      return settings.risk?.lowThreshold ?? 33
    case 'risk.highThreshold':
      return settings.risk?.highThreshold ?? 66
    case 'risk.minCoverage':
      return settings.risk?.minCoverage ?? 4
    case 'risk.algorithm':
      return settings.risk?.algorithm ?? 'LOGREG'
    case 'kpi.weightTime':
      return settings.kpi?.weightTime ?? 0.5
    case 'kpi.weightReopen':
      return settings.kpi?.weightReopen ?? 0.2
    case 'kpi.weightRating':
      return settings.kpi?.weightRating ?? 0.3
    case 'reco.kpiHigh':
      return settings.reco?.kpiHigh ?? 75
    case 'reco.kpiMid':
      return settings.reco?.kpiMid ?? 50
    case 'rewards.levelSPct':
      return settings.rewards?.levelSPct ?? 5
    case 'rewards.levelMPct':
      return settings.rewards?.levelMPct ?? 10
    case 'rewards.levelLPct':
      return settings.rewards?.levelLPct ?? 15
    case 'rewards.maxBonusPct':
      return settings.rewards?.maxBonusPct ?? 30
    case 'rewards.retentionMultiplier':
      return settings.rewards?.retentionMultiplier ?? 1
    case 'rewards.hrApprovalLimit':
      return settings.rewards?.hrApprovalLimit ?? 20000
    case 'actions.slaReminderHours':
      return settings.actions?.slaReminderHours ?? 48
    case 'actions.slaEscalationBusinessDays':
      return settings.actions?.slaEscalationBusinessDays ?? 5
    case 'surveys.minGroupSize':
      return settings.surveys?.minGroupSize ?? 5
    case 'org.dataUsageNotice':
      return DEFAULT_NOTICE
    default:
      return DEFAULTS[key] ?? ''
  }
}

function textValue(settings: SettingsResponse, key: string): string {
  return String(settingValue(settings, key) ?? '')
}

function numericValue(settings: SettingsResponse, key: string): number {
  return Number(settingValue(settings, key) ?? DEFAULTS[key] ?? 0)
}

/** UX-HR-8 / FR-SET-1…3: настройки организации по группам, каждая — с подсказкой и сохранением. */
export function SettingsPage() {
  const settings = useSettings()
  const canRecalculate = useAuth().has('risk.recalculate')

  return (
    <div className={styles.page}>
      <div className={styles.head}>
        <div className="ks-col" style={{ gap: 4, minWidth: 0 }}>
          <div className="ks-row" style={{ gap: 10, flexWrap: 'wrap' }}>
            <h2 className="ks-h1">Настройки организации</h2>
            <Badge tone="outline">только HR</Badge>
          </div>
          <p className="ks-sm ks-muted">
            Пороги, веса и лимиты — не константы кода: изменение записывается в журнал аудита со старым и новым
            значением. Рядом с каждым полем — значение по умолчанию.
          </p>
        </div>
        <Link to="/system/audit" className="ks-btn ks-btn--outline ks-btn--sm">
          Журнал изменений
        </Link>
      </div>

      {settings.isLoading ? (
        <div className="ks-col" style={{ gap: 14 }} aria-busy>
          <Skeleton height={180} />
          <Skeleton height={180} />
          <Skeleton height={140} />
        </div>
      ) : settings.isError ? (
        <Card>
          <ErrorState
            title="Не удалось загрузить настройки"
            message={errorText(settings.error)}
            onRetry={() => void settings.refetch()}
          />
        </Card>
      ) : !settings.data ? (
        <Card>
          <EmptyState icon="⚙" title="Настройки недоступны" description="Сервер не вернул значения настроек." />
        </Card>
      ) : (
        <>
          <OrganisationSettings />
          <RiskSettings settings={settings.data} canRecalculate={canRecalculate} />
          <KpiSettings settings={settings.data} />
          <RecoSettings settings={settings.data} />
          <RewardsSettings settings={settings.data} />
          <ActionSlaSettings settings={settings.data} />
          <SurveySettings settings={settings.data} />
        </>
      )}
    </div>
  )
}

/* ------------------------------- Организация ------------------------------- */

const WEEKDAYS = [
  { label: 'Пн', bit: 1 << 0 },
  { label: 'Вт', bit: 1 << 1 },
  { label: 'Ср', bit: 1 << 2 },
  { label: 'Чт', bit: 1 << 3 },
  { label: 'Пт', bit: 1 << 4 },
  { label: 'Сб', bit: 1 << 5 },
  { label: 'Вс', bit: 1 << 6 },
]

function OrganisationSettings() {
  const toast = useToast()
  const org = useOrg()
  const update = useUpdateOrg()

  const [name, setName] = useState(org.data?.name ?? '')
  const [currency, setCurrency] = useState(org.data?.currency ?? 'KGS')
  const [timezone, setTimezone] = useState(org.data?.timezone ?? 'Asia/Bishkek')
  const [mask, setMask] = useState(org.data?.workDaysMask ?? 62)
  const [hours, setHours] = useState(String(org.data?.workHoursPerDay ?? 8))
  const [error, setError] = useState<string | null>(null)

  // Данные приходят асинхронно: пока их нет, форма пустая, поэтому сбрасываем поля, когда ответ пришёл.
  const serverSignature = `${org.data?.name ?? ''}|${org.data?.currency ?? ''}|${org.data?.timezone ?? ''}|${org.data?.workDaysMask ?? ''}|${org.data?.workHoursPerDay ?? ''}`
  const [signature, setSignature] = useState(serverSignature)
  if (org.data && signature !== serverSignature) {
    setSignature(serverSignature)
    setName(org.data.name)
    setCurrency(org.data.currency)
    setTimezone(org.data.timezone)
    setMask(org.data.workDaysMask)
    setHours(String(org.data.workHoursPerDay))
  }

  const submit = async () => {
    if (!name.trim()) {
      setError('Название организации не может быть пустым.')
      return
    }
    const hoursValue = Number(hours)
    if (!Number.isFinite(hoursValue) || hoursValue < 1 || hoursValue > 24) {
      setError('Норма часов в день — от 1 до 24.')
      return
    }
    setError(null)
    try {
      await update.mutateAsync({ name: name.trim(), currency, timezone, workDaysMask: mask, workHoursPerDay: hoursValue })
      toast.push('Профиль организации сохранён', 'success')
    } catch (cause) {
      setError(errorText(cause))
    }
  }

  return (
    <Card title="Организация" actions={<span className="ks-xs">профиль и рабочий календарь</span>}>
      {org.isLoading ? (
        <Skeleton height={140} />
      ) : org.isError ? (
        <ErrorState message={errorText(org.error)} onRetry={() => void org.refetch()} />
      ) : (
        <form
          className="ks-col"
          style={{ gap: 14 }}
          noValidate
          onSubmit={(event) => {
            event.preventDefault()
            void submit()
          }}
        >
          <div className={styles.settingRow}>
            <div className={styles.settingLabel}>
              Название
              <span className={styles.settingHint}>Показывается в шапке и в письмах-приглашениях</span>
            </div>
            <div className={styles.control}>
              <input
                className="ks-input"
                aria-label="Название организации"
                value={name}
                onChange={(event) => setName(event.target.value)}
              />
            </div>
            <span className={styles.settingHint}>Меняется вместе с валютой и часовым поясом.</span>
            <span />
          </div>

          <div className={styles.settingRow}>
            <div className={styles.settingLabel}>
              Валюта
              <span className={styles.settingHint}>В ней считаются бюджеты и премии</span>
            </div>
            <div className={styles.control}>
              <select
                className="ks-select"
                aria-label="Валюта"
                value={currency}
                onChange={(event) => setCurrency(event.target.value)}
              >
                {CURRENCIES.map((code) => (
                  <option key={code} value={code}>
                    {code}
                  </option>
                ))}
              </select>
            </div>
            <span className={styles.settingHint}>По умолчанию: KGS</span>
            <span />
          </div>

          <div className={styles.settingRow}>
            <div className={styles.settingLabel}>
              Часовой пояс
              <span className={styles.settingHint}>В нём считаются рабочие дни, ночные задачи и KPI-месяц</span>
            </div>
            <div className={styles.control}>
              <select
                className="ks-select"
                aria-label="Часовой пояс"
                value={timezone}
                onChange={(event) => setTimezone(event.target.value)}
              >
                {TIMEZONES.map((zone) => (
                  <option key={zone} value={zone}>
                    {zone}
                  </option>
                ))}
              </select>
            </div>
            <span className={styles.settingHint}>По умолчанию: Asia/Bishkek</span>
            <span />
          </div>

          <div className={styles.settingRow}>
            <div className={styles.settingLabel}>
              Рабочие дни
              <span className={styles.settingHint}>Влияют на ёмкость, переработки и нагрузку</span>
            </div>
            <div className={`${styles.control} ${styles.weekdays}`} role="group" aria-label="Рабочие дни недели">
              {WEEKDAYS.map((day) => (
                <label key={day.label} className="ks-row" style={{ gap: 5, alignItems: 'center' }}>
                  <input
                    type="checkbox"
                    checked={(mask & day.bit) !== 0}
                    onChange={(event) =>
                      setMask((current) => (event.target.checked ? current | day.bit : current & ~day.bit))
                    }
                  />
                  <span className="ks-sm">{day.label}</span>
                </label>
              ))}
            </div>
            <span className={styles.settingHint}>По умолчанию: Пн–Пт</span>
            <span />
          </div>

          <div className={styles.settingRow}>
            <div className={styles.settingLabel}>
              Норма часов в день
              <span className={styles.settingHint}>Часы сверх нормы считаются переработкой</span>
            </div>
            <div className={styles.control}>
              <input
                className="ks-input"
                aria-label="Норма часов в день"
                inputMode="decimal"
                value={hours}
                onChange={(event) => setHours(event.target.value)}
              />
            </div>
            <span className={styles.settingHint}>По умолчанию: 8 ч</span>
            <span />
          </div>

          {error ? (
            <div className="ks-banner ks-banner--danger" role="alert">
              {error}
            </div>
          ) : null}

          <div className={styles.rowActions} style={{ justifyContent: 'flex-end' }}>
            <Button type="submit" size="sm" loading={update.isPending}>
              Сохранить профиль
            </Button>
          </div>
        </form>
      )}

      <Holidays />
    </Card>
  )
}

function Holidays() {
  const toast = useToast()
  const [year, setYear] = useState(new Date().getFullYear())
  const holidays = useHolidays(year)
  const add = useAddHoliday()
  const remove = useDeleteHoliday()
  const [date, setDate] = useState(toIso(new Date()))
  const [title, setTitle] = useState('')
  const [error, setError] = useState<string | null>(null)

  const submit = async () => {
    if (!date) {
      setError('Укажите дату праздника.')
      return
    }
    setError(null)
    try {
      await add.mutateAsync({ date, name: title.trim() || undefined })
      setTitle('')
      toast.push('Праздник добавлен', 'success')
    } catch (cause) {
      setError(errorText(cause))
    }
  }

  return (
    <div className="ks-col" style={{ gap: 12, marginTop: 16, paddingTop: 16, borderTop: '1px solid var(--line)' }}>
      <div className="ks-row" style={{ justifyContent: 'space-between', gap: 10, flexWrap: 'wrap' }}>
        <div className="ks-col" style={{ gap: 2 }}>
          <strong className="ks-h3">Праздники</strong>
          <span className="ks-xs">Нерабочие даты: уменьшают ёмкость и не считаются переработкой</span>
        </div>
        <label className="ks-xs" style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
          Год
          <select
            className="ks-select"
            style={{ width: 96, minHeight: 30 }}
            value={year}
            aria-label="Год праздников"
            onChange={(event) => setYear(Number(event.target.value))}
          >
            {[0, 1, 2].map((offset) => {
              const value = new Date().getFullYear() + offset
              return (
                <option key={value} value={value}>
                  {value}
                </option>
              )
            })}
          </select>
        </label>
      </div>

      <form
        className={styles.holidayForm}
        noValidate
        onSubmit={(event) => {
          event.preventDefault()
          void submit()
        }}
      >
        <Field label="Дата" htmlFor="holiday-date">
          <input
            id="holiday-date"
            className="ks-input"
            type="date"
            value={date}
            onChange={(event) => setDate(event.target.value)}
          />
        </Field>
        <Field label="Название" htmlFor="holiday-name" error={error ?? undefined}>
          <input
            id="holiday-name"
            className="ks-input"
            maxLength={120}
            value={title}
            onChange={(event) => setTitle(event.target.value)}
          />
        </Field>
        <Button type="submit" variant="outline" size="sm" loading={add.isPending}>
          Добавить
        </Button>
      </form>

      {holidays.isLoading ? (
        <Skeleton height={48} />
      ) : holidays.isError ? (
        <ErrorState message={errorText(holidays.error)} onRetry={() => void holidays.refetch()} />
      ) : (holidays.data ?? []).length === 0 ? (
        <p className="ks-xs" style={{ margin: 0 }}>
          Праздников на {year} год нет.
        </p>
      ) : (
        <ul className={styles.holidayList}>
          {(holidays.data ?? []).map((holiday: HolidayDto) => (
            <li key={holiday.id} className={styles.holidayItem}>
              <span>
                <span className="ks-nums">{formatDate(holiday.date)}</span>
                {holiday.name ? ` — ${holiday.name}` : ''}
              </span>
              <Button
                variant="ghost"
                size="sm"
                aria-label={`Удалить праздник ${formatDate(holiday.date)}`}
                loading={remove.isPending}
                onClick={async () => {
                  try {
                    await remove.mutateAsync(holiday.id)
                    toast.push('Праздник удалён', 'success')
                  } catch (cause) {
                    toast.push(errorText(cause), 'error')
                  }
                }}
              >
                Удалить
              </Button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

/* ---------------------------------- Риск ---------------------------------- */

function RiskSettings({ settings, canRecalculate }: { settings: SettingsResponse; canRecalculate: boolean }) {
  const recalc = useRecalculate()
  const [recalculateSnapshots, setRecalculateSnapshots] = useState(true)
  const [jobId, setJobId] = useState<string | null>(null)
  const job = useRiskJob(jobId)

  const low = numericValue(settings, 'risk.lowThreshold')
  const high = numericValue(settings, 'risk.highThreshold')

  const afterSave = (key: string) => {
    if (!canRecalculate || !recalculateSnapshots) return
    if (key !== 'risk.lowThreshold' && key !== 'risk.highThreshold') return
    void recalc
      .mutateAsync()
      .then((result) => setJobId(result.jobId))
      .catch(() => undefined)
  }

  const percent = job.data?.total
    ? Math.round(((job.data.processed ?? 0) / job.data.total) * 100)
    : 0

  return (
    <Card title="Риск" actions={<span className="ks-xs">пороги, покрытие и алгоритм</span>}>
      <div className="ks-col" style={{ gap: 4 }}>
        <SettingNumber
          settingKey="risk.lowThreshold"
          label="Низкий порог"
          hint="Балл ниже порога — низкий уровень внимания"
          defaultValue={DEFAULTS['risk.lowThreshold'] as number}
          value={low}
          min={1}
          max={98}
          validate={(next) =>
            next <= 0 || next >= 100
              ? 'Порог — от 1 до 99.'
              : next >= high
                ? 'Низкий порог должен быть меньше высокого.'
                : null
          }
          onSaved={afterSave}
        />
        <SettingNumber
          settingKey="risk.highThreshold"
          label="Высокий порог"
          hint="Балл от этого значения — высокий уровень внимания"
          defaultValue={DEFAULTS['risk.highThreshold'] as number}
          value={high}
          min={2}
          max={99}
          validate={(next) =>
            next <= low
              ? 'Высокий порог должен быть больше низкого.'
              : next >= 100
                ? 'Порог должен быть меньше 100.'
                : null
          }
          onSaved={afterSave}
        />
        <SettingNumber
          settingKey="risk.minCoverage"
          label="Порог покрытия данных"
          hint="Сколько признаков из 7 должно быть рассчитано по факту, иначе уровня нет"
          defaultValue={DEFAULTS['risk.minCoverage'] as number}
          value={numericValue(settings, 'risk.minCoverage')}
          min={1}
          max={7}
          suffix="из 7"
        />
        <SettingSelect
          settingKey="risk.algorithm"
          label="Алгоритм оценки"
          hint="Смена алгоритма с подтверждением и пересчётом — на вкладке «Модель»; здесь сохраняется выбор"
          value={textValue(settings, 'risk.algorithm')}
          options={Object.entries(ALGORITHMS).map(([code, meta]) => ({ value: code, label: meta.label }))}
          defaultLabel={labelOf(ALGORITHMS, String(DEFAULTS['risk.algorithm']))}
        />
      </div>

      <div className="ks-col" style={{ gap: 10, marginTop: 14 }}>
        <label className={styles.checkboxRow}>
          <input
            type="checkbox"
            checked={recalculateSnapshots}
            aria-describedby="risk-recalc-hint"
            onChange={(event) => setRecalculateSnapshots(event.target.checked)}
          />
          <span className="ks-col" style={{ gap: 2 }}>
            <span className="ks-sm">Пересчитать уровни существующих снимков</span>
            <span className="ks-xs" id="risk-recalc-hint">
              Баллы не пересчитываются — уровни «низкий», «средний» и «высокий» пересчитываются по новым порогам. Это
              может занять время при большой организации.
            </span>
          </span>
        </label>

        {!canRecalculate ? (
          <p className="ks-xs" style={{ margin: 0 }}>
            Пересчёт запускает пользователь с правом «пересчитывать риск». Сохранение порогов доступно и без него.
          </p>
        ) : null}

        {job.data ? (
          <div className={styles.job} role="status">
            <span className="ks-sm">
              Пересчёт: {JOB_STATUS_LABELS[job.data.status] ?? 'Выполняется'} · {job.data.processed ?? 0} из{' '}
              {job.data.total ?? 0}
              {job.data.failed ? ` · ошибок: ${job.data.failed}` : ''}
            </span>
            <Progress
              value={percent}
              label={`Пересчёт уровней: ${percent}%`}
              valueText={`${job.data.processed ?? 0} из ${job.data.total ?? 0}`}
              tone={job.data.status === 'FAILED' ? 'danger' : job.data.status === 'DONE' ? 'ok' : 'brand'}
            />
          </div>
        ) : null}

        {job.isError ? (
          <p className={styles.error} style={{ margin: 0 }}>
            {errorText(job.error)}
          </p>
        ) : null}
      </div>
    </Card>
  )
}

/* ----------------------------------- KPI ----------------------------------- */

function KpiSettings({ settings }: { settings: SettingsResponse }) {
  const time = numericValue(settings, 'kpi.weightTime')
  const reopen = numericValue(settings, 'kpi.weightReopen')
  const rating = numericValue(settings, 'kpi.weightRating')
  const sum = Math.round((time + reopen + rating) * 1000) / 1000
  const valid = Math.abs(sum - 1) < 0.001

  return (
    <Card
      title="Веса KPI"
      actions={
        <span className={valid ? styles.weightSum : `${styles.weightSum} ${styles.weightSumBad}`}>
          Сумма: {number(sum, 2)}
        </span>
      }
    >
      <div className="ks-col" style={{ gap: 4 }}>
        <SettingNumber
          settingKey="kpi.weightTime"
          label="Вес «в срок»"
          hint="Доля задач, завершённых в срок"
          defaultValue={DEFAULTS['kpi.weightTime'] as number}
          value={time}
          min={0}
          max={1}
          step="0.05"
          validate={(next) => (Math.abs(next + reopen + rating - 1) > 0.001 ? 'Сумма весов должна быть равна 1.' : null)}
        />
        <SettingNumber
          settingKey="kpi.weightReopen"
          label="Вес «без переоткрытий»"
          hint="Доля задач без возврата в работу"
          defaultValue={DEFAULTS['kpi.weightReopen'] as number}
          value={reopen}
          min={0}
          max={1}
          step="0.05"
          validate={(next) => (Math.abs(time + next + rating - 1) > 0.001 ? 'Сумма весов должна быть равна 1.' : null)}
        />
        <SettingNumber
          settingKey="kpi.weightRating"
          label="Вес оценки руководителя"
          hint="Оценка 1–5 за месяц. Если её нет — веса перенормируются"
          defaultValue={DEFAULTS['kpi.weightRating'] as number}
          value={rating}
          min={0}
          max={1}
          step="0.05"
          validate={(next) => (Math.abs(time + reopen + next - 1) > 0.001 ? 'Сумма весов должна быть равна 1.' : null)}
        />
      </div>
      {!valid ? (
        <p className={styles.error} style={{ margin: '10px 0 0' }}>
          Сейчас сумма весов {number(sum, 3)}. Сохранить отдельный вес можно, только если сумма останется равной 1.
        </p>
      ) : null}
    </Card>
  )
}

/* ------------------------------ Рекомендации ------------------------------ */

function RecoSettings({ settings }: { settings: SettingsResponse }) {
  const high = numericValue(settings, 'reco.kpiHigh')
  const mid = numericValue(settings, 'reco.kpiMid')

  return (
    <Card title="Пороги рекомендаций" actions={<span className="ks-xs">матрица «риск × KPI»</span>}>
      <div className="ks-col" style={{ gap: 4 }}>
        <SettingNumber
          settingKey="reco.kpiHigh"
          label="KPI «высокий»"
          hint="От этого значения KPI считается высоким"
          defaultValue={DEFAULTS['reco.kpiHigh'] as number}
          value={high}
          min={0}
          max={100}
          validate={(next) => (next <= mid ? 'Порог «высокий» должен быть больше «среднего».' : null)}
        />
        <SettingNumber
          settingKey="reco.kpiMid"
          label="KPI «средний»"
          hint="Ниже этого значения KPI считается низким"
          defaultValue={DEFAULTS['reco.kpiMid'] as number}
          value={mid}
          min={0}
          max={100}
          validate={(next) => (next >= high ? 'Порог «средний» должен быть меньше «высокого».' : null)}
        />
      </div>
    </Card>
  )
}

/* -------------------------------- Поощрения -------------------------------- */

function RewardsSettings({ settings }: { settings: SettingsResponse }) {
  const currency = useAuth().me?.organization.currency ?? 'KGS'
  const multiplier = numericValue(settings, 'rewards.retentionMultiplier')

  return (
    <Card title="Поощрения" actions={<span className="ks-xs">проценты от оклада и лимит утверждения</span>}>
      <div className="ks-col" style={{ gap: 4 }}>
        <SettingNumber
          settingKey="rewards.levelSPct"
          label="Уровень S, % от оклада"
          hint="Базовый уровень поощрения"
          defaultValue={DEFAULTS['rewards.levelSPct'] as number}
          value={numericValue(settings, 'rewards.levelSPct')}
          min={0}
          max={100}
          suffix="%"
        />
        <SettingNumber
          settingKey="rewards.levelMPct"
          label="Уровень M, % от оклада"
          hint="Средний уровень поощрения"
          defaultValue={DEFAULTS['rewards.levelMPct'] as number}
          value={numericValue(settings, 'rewards.levelMPct')}
          min={0}
          max={100}
          suffix="%"
        />
        <SettingNumber
          settingKey="rewards.levelLPct"
          label="Уровень L, % от оклада"
          hint="Максимальный уровень поощрения"
          defaultValue={DEFAULTS['rewards.levelLPct'] as number}
          value={numericValue(settings, 'rewards.levelLPct')}
          min={0}
          max={100}
          suffix="%"
        />
        <SettingNumber
          settingKey="rewards.maxBonusPct"
          label="Максимум за одно действие, %"
          hint="Ограничение суммы премии независимо от уровня"
          defaultValue={DEFAULTS['rewards.maxBonusPct'] as number}
          value={numericValue(settings, 'rewards.maxBonusPct')}
          min={0}
          max={100}
          suffix="%"
        />
        <SettingNumber
          settingKey="rewards.retentionMultiplier"
          label="Множитель удержания"
          hint="Применяется к сегменту «Удерживать в приоритете», диапазон 1.0–1.5"
          defaultValue={DEFAULTS['rewards.retentionMultiplier'] as number}
          value={multiplier}
          min={1}
          max={1.5}
          step="0.05"
          validate={(next) => (next < 1 || next > 1.5 ? 'Множитель — от 1.0 до 1.5.' : null)}
        />
        <SettingNumber
          settingKey="rewards.hrApprovalLimit"
          label={`Лимит утверждения HR, ${currency}`}
          hint="Премии выше лимита утверждает владелец"
          defaultValue={DEFAULTS['rewards.hrApprovalLimit'] as number}
          value={numericValue(settings, 'rewards.hrApprovalLimit')}
          min={0}
          max={1_000_000_000}
          format={(value) => money(value, currency)}
        />
      </div>
    </Card>
  )
}

/* ------------------------------ SLA действий ------------------------------ */

function ActionSlaSettings({ settings }: { settings: SettingsResponse }) {
  return (
    <Card title="Сроки действий" actions={<span className="ks-xs">SLA согласования и исполнения</span>}>
      <div className="ks-col" style={{ gap: 4 }}>
        <SettingNumber
          settingKey="actions.slaReminderHours"
          label="Напоминание, часов"
          hint="Сколько ждать решения по предложению до напоминания утверждающему"
          defaultValue={DEFAULTS['actions.slaReminderHours'] as number}
          value={numericValue(settings, 'actions.slaReminderHours')}
          min={1}
          max={720}
          suffix="ч"
        />
        <SettingNumber
          settingKey="actions.slaEscalationBusinessDays"
          label="Эскалация, рабочих дней"
          hint="После этого срока владелец получает уведомление"
          defaultValue={DEFAULTS['actions.slaEscalationBusinessDays'] as number}
          value={numericValue(settings, 'actions.slaEscalationBusinessDays')}
          min={1}
          max={720}
          suffix="дн."
        />
      </div>
    </Card>
  )
}

/* ---------------------------------- Пульс ---------------------------------- */

function SurveySettings({ settings }: { settings: SettingsResponse }) {
  return (
    <Card title="Пульс-опрос" actions={<span className="ks-xs">порог группы и текст о данных</span>}>
      <div className="ks-col" style={{ gap: 4 }}>
        <SettingNumber
          settingKey="surveys.minGroupSize"
          label="Минимальный размер группы"
          hint="Агрегаты показываются, только если в группе не меньше человек — иначе ответы легко узнать"
          defaultValue={DEFAULTS['surveys.minGroupSize'] as number}
          value={numericValue(settings, 'surveys.minGroupSize')}
          min={1}
          max={50}
          suffix="чел."
        />
        <SettingText
          settingKey="org.dataUsageNotice"
          label="Текст о том, как используются ответы"
          hint="Показывается сотруднику перед первым прохождением. Опроc не анонимный — скажите об этом прямо"
          value={textValue(settings, 'org.dataUsageNotice')}
          validate={(next) =>
            next.trim().length < 20 || next.trim().length > 4000 ? 'Текст — от 20 до 4000 символов.' : null
          }
        />
      </div>
    </Card>
  )
}

/* --------------------------- Строки настроек ------------------------------ */

function SettingNumber({
  settingKey,
  label,
  hint,
  defaultValue,
  value,
  min,
  max,
  step,
  suffix,
  format,
  validate,
  onSaved,
}: {
  settingKey: string
  label: string
  hint?: string
  defaultValue: number
  value: number
  min?: number
  max?: number
  step?: string
  suffix?: string
  format?: (value: number) => string
  validate?: (next: number) => string | null
  onSaved?: (key: string) => void
}) {
  const save = useUpdateSetting()
  const toast = useToast()
  const [draft, setDraft] = useState(String(value))
  const [error, setError] = useState<string | null>(null)
  const [savedAt, setSavedAt] = useState(false)

  const current = String(value)
  const dirty = draft.trim() !== current

  // Сервер вернул новое значение — подтягиваем его в поле, не теряя фокус при простом наборе текста.
  const [renderedValue, setRenderedValue] = useState(current)
  if (renderedValue !== current) {
    setRenderedValue(current)
    setDraft(current)
    setError(null)
  }

  const submit = async () => {
    const next = Number(draft.replace(',', '.'))
    if (!Number.isFinite(next)) {
      setError('Введите число.')
      return
    }
    if (min !== undefined && next < min) {
      setError(`Значение не может быть меньше ${min}.`)
      return
    }
    if (max !== undefined && next > max) {
      setError(`Значение не может быть больше ${max}.`)
      return
    }
    const custom = validate?.(next)
    if (custom) {
      setError(custom)
      return
    }
    setError(null)
    try {
      await save.mutateAsync({ key: settingKey, value: next })
      setSavedAt(true)
      window.setTimeout(() => setSavedAt(false), 3000)
      toast.push(`${label}: сохранено`, 'success')
      onSaved?.(settingKey)
    } catch (cause) {
      setError(errorText(cause))
    }
  }

  return (
    <div className={styles.settingRow}>
      <div className={styles.settingLabel}>
        {label}
        {hint ? <span className={styles.settingHint}>{hint}</span> : null}
      </div>
      <div className={styles.control}>
        <input
          className="ks-input"
          aria-label={label}
          inputMode="decimal"
          min={min}
          max={max}
          step={step}
          value={draft}
          onChange={(event) => {
            setDraft(event.target.value)
            setError(null)
          }}
          onKeyDown={(event) => {
            if (event.key === 'Enter') {
              event.preventDefault()
              if (dirty) void submit()
            }
          }}
        />
        {error ? (
          <span className={styles.error} role="alert">
            {error}
          </span>
        ) : savedAt ? (
          <span className={styles.saved}>Сохранено</span>
        ) : null}
      </div>
      <span className={styles.settingHint}>
        По умолчанию: {format ? format(defaultValue) : `${number(defaultValue, String(defaultValue).includes('.') ? 2 : 0)}${suffix ? ` ${suffix}` : ''}`}
      </span>
      <div className={styles.rowActions}>
        <Button size="sm" variant="outline" disabled={!dirty} loading={save.isPending} onClick={() => void submit()}>
          Сохранить
        </Button>
      </div>
    </div>
  )
}

function SettingText({
  settingKey,
  label,
  hint,
  value,
  validate,
}: {
  settingKey: string
  label: string
  hint?: string
  value: string
  validate?: (next: string) => string | null
}) {
  const save = useUpdateSetting()
  const toast = useToast()
  const [draft, setDraft] = useState(value)
  const [error, setError] = useState<string | null>(null)

  const [renderedValue, setRenderedValue] = useState(value)
  if (renderedValue !== value) {
    setRenderedValue(value)
    setDraft(value)
  }

  const dirty = draft !== value
  const submit = async () => {
    const custom = validate?.(draft)
    if (custom) {
      setError(custom)
      return
    }
    setError(null)
    try {
      await save.mutateAsync({ key: settingKey, value: draft.trim() })
      toast.push('Текст сохранён', 'success')
    } catch (cause) {
      setError(errorText(cause))
    }
  }

  return (
    <div className={styles.settingRow}>
      <div className={styles.settingLabel}>
        {label}
        {hint ? <span className={styles.settingHint}>{hint}</span> : null}
      </div>
      <div className={styles.control} style={{ gridColumn: 'span 2' }}>
        <textarea
          className="ks-textarea"
          aria-label={label}
          rows={4}
          maxLength={4000}
          value={draft}
          onChange={(event) => {
            setDraft(event.target.value)
            setError(null)
          }}
        />
        {error ? (
          <span className={styles.error} role="alert">
            {error}
          </span>
        ) : (
          <span className="ks-xs">{draft.length} / 4000</span>
        )}
      </div>
      <div className={styles.rowActions}>
        <Button size="sm" variant="outline" disabled={!dirty} loading={save.isPending} onClick={() => void submit()}>
          Сохранить
        </Button>
      </div>
    </div>
  )
}

function SettingSelect({
  settingKey,
  label,
  hint,
  value,
  options,
  defaultLabel,
}: {
  settingKey: string
  label: string
  hint?: string
  value: string
  options: { value: string; label: string }[]
  defaultLabel?: string
}) {
  const save = useUpdateSetting()
  const toast = useToast()
  const [error, setError] = useState<string | null>(null)

  return (
    <div className={styles.settingRow}>
      <div className={styles.settingLabel}>
        {label}
        {hint ? <span className={styles.settingHint}>{hint}</span> : null}
      </div>
      <div className={styles.control}>
        <select
          className="ks-select"
          aria-label={label}
          value={value}
          onChange={async (event) => {
            try {
              await save.mutateAsync({ key: settingKey, value: event.target.value })
              toast.push(`${label}: сохранено`, 'success')
              setError(null)
            } catch (cause) {
              setError(errorText(cause))
            }
          }}
        >
          {options.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>
        {error ? (
          <span className={styles.error} role="alert">
            {error}
          </span>
        ) : null}
      </div>
      <span className={styles.settingHint}>
        По умолчанию: {defaultLabel ?? String(DEFAULTS[settingKey] ?? '—')}
      </span>
      <span />
    </div>
  )
}
