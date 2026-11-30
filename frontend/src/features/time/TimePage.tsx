import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { Can, useAuth } from '@/app/auth'
import {
  useAbsences,
  useCreateAbsence,
  useDeleteAbsence,
  useEmployees,
  useOrg,
  useSaveTimeEntry,
  useTimeEntries,
} from '@/api/hooks'
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Modal,
  PageHeader,
  Segmented,
  Skeleton,
  useConfirm,
  useToast,
} from '@/design/ui'
import { ABSENCE_TYPES, TIME_SOURCES, meta, number, plural } from '@/shared/enums'
import { addDaysIso, formatDateRu, formatRangeRu, todayIso, weekDates, weekStartIso } from '@/shared/dates'
import { errorText } from '@/shared/errors'
import { useUrlState } from '@/shared/url'
import styles from './TimePage.module.css'

const ABSENCE_LIST = ['VACATION', 'SICK', 'OTHER'] as const

const absenceSchema = z
  .object({
    dateFrom: z.string().min(1, 'Укажите дату начала'),
    dateTo: z.string().min(1, 'Укажите дату окончания'),
    type: z.enum(ABSENCE_LIST),
  })
  .refine((value) => value.dateTo >= value.dateFrom, {
    path: ['dateTo'],
    message: 'Дата окончания раньше даты начала',
  })

type AbsenceForm = z.infer<typeof absenceSchema>

/** UX-TM-1 / UX-ST-3: недельная сетка часов и отсутствия; HR и руководитель переключаются на команду. */
export function TimePage() {
  const { me, has, scopeOf } = useAuth()
  const { params, update } = useUrlState()
  const org = useOrg()
  const canSwitch = scopeOf('timeentry.write') === 'ALL' || scopeOf('timeentry.write') === 'TEAM'
  const employees = useEmployees({ size: 100, status: 'ACTIVE' }, canSwitch)

  const mode = canSwitch && params.get('mode') === 'team' ? 'team' : 'me'
  const teamEmployee = params.get('employee') ?? ''
  const week = params.get('week') ?? weekStartIso()
  const days = weekDates(week)
  const from = days[0]?.iso ?? week
  const to = days[6]?.iso ?? week

  const ownEmployeeId = me?.user.employeeId ?? ''
  const employeeId = mode === 'team' ? teamEmployee : ownEmployeeId
  const targetName =
    mode === 'team'
      ? (employees.data?.items ?? []).find((item) => item.id === teamEmployee)?.fullName
      : me?.user.fullName

  const timeEntries = useTimeEntries({ employeeId: employeeId || undefined, from, to, size: 100 })
  const absences = useAbsences({ employeeId: employeeId || undefined, from, to, size: 100 })
  const saveEntry = useSaveTimeEntry()
  const createAbsence = useCreateAbsence()
  const deleteAbsence = useDeleteAbsence()
  const toast = useToast()
  const confirm = useConfirm()

  const [editing, setEditing] = useState<{ date: string; week: string; employee: string } | null>(null)
  const [customHours, setCustomHours] = useState('')
  const [absenceOpen, setAbsenceOpen] = useState(false)
  const [pendingDate, setPendingDate] = useState<string | null>(null)

  const editingDate = editing && editing.week === week && editing.employee === employeeId ? editing.date : null

  const normPerDay = org.data?.workHoursPerDay ?? 8
  const weekNorm = normPerDay * 5

  const hoursByDate = new Map<string, number>()
  const manualEntryByDate = new Map<string, string>()
  ;(timeEntries.data?.items ?? []).forEach((entry) => {
    hoursByDate.set(entry.date, (hoursByDate.get(entry.date) ?? 0) + entry.hours)
    if (entry.source === 'MANUAL' && !entry.taskId) manualEntryByDate.set(entry.date, entry.id)
  })
  const total = Array.from(hoursByDate.values()).reduce((sum, hours) => sum + hours, 0)

  const save = (date: string, hours: number) => {
    if (!employeeId) return
    setPendingDate(date)
    saveEntry.mutate(
      {
        entryId: manualEntryByDate.get(date),
        employeeId: mode === 'team' ? employeeId : undefined,
        date,
        hours,
      },
      {
        onSuccess: () => {
          toast.push(`Сохранено: ${number(hours, hours % 1 === 0 ? 0 : 1)} ч`, 'success')
          setEditing(null)
          setCustomHours('')
        },
        onError: (error) => toast.push(errorText(error), 'error'),
        onSettled: () => setPendingDate(null),
      },
    )
  }

  const shiftWeek = (delta: number) => update({ week: addDaysIso(week, delta * 7) })
  const today = todayIso()

  return (
    <div className={styles.page}>
      <PageHeader
        title="Часы и отсутствия"
        subtitle="Норма — из рабочего календаря организации. Часы сверх нормы считаются переработкой; отсутствия уменьшают ёмкость."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Часы и отсутствия' }]}
        badge={<Badge tone="outline">{targetName ?? 'Вы'}</Badge>}
        actions={
          <Can permission="absence.write">
            <Button size="sm" onClick={() => setAbsenceOpen(true)} disabled={!employeeId}>
              Добавить отсутствие
            </Button>
          </Can>
        }
      />

      <div className={styles.toolbar}>
        {canSwitch ? (
          <Segmented
            label="Чьи часы"
            items={[
              { id: 'me', label: 'Я' },
              { id: 'team', label: 'Команда' },
            ]}
            value={mode}
            onChange={(value) =>
              update({ mode: value === 'team' ? 'team' : null, employee: value === 'team' ? teamEmployee || null : null })
            }
          />
        ) : null}

        {mode === 'team' ? (
          <>
            <label className="ks-visually-hidden" htmlFor="time-employee">
              Сотрудник
            </label>
            <select
              id="time-employee"
              className="ks-select"
              style={{ width: 'auto', minHeight: 34 }}
              value={teamEmployee}
              onChange={(event) => update({ employee: event.target.value || null })}
            >
              <option value="">Выберите сотрудника</option>
              {(employees.data?.items ?? []).map((employee) => (
                <option key={employee.id} value={employee.id}>
                  {employee.fullName}
                </option>
              ))}
            </select>
          </>
        ) : null}

        <span className="ks-grow" />

        <div className={styles.weekNav}>
          <Button variant="outline" size="sm" aria-label="Предыдущая неделя" onClick={() => shiftWeek(-1)}>
            ←
          </Button>
          <span className={styles.weekLabel}>
            {formatRangeRu(from, to)}{' '}
            {week === weekStartIso() ? <span className="ks-xs">· текущая</span> : null}
          </span>
          <Button variant="outline" size="sm" aria-label="Следующая неделя" onClick={() => shiftWeek(1)}>
            →
          </Button>
          <Button variant="ghost" size="sm" onClick={() => update({ week: null })}>
            Сегодня
          </Button>
        </div>
      </div>

      {!employeeId ? (
        <EmptyState
          icon="◷"
          title="Выберите сотрудника"
          description="В режиме «Команда» часы и отсутствия показываются по выбранному сотруднику."
        />
      ) : timeEntries.isLoading ? (
        <div className={styles.grid} aria-busy>
          {days.map((day) => (
            <Skeleton key={day.iso} height={168} />
          ))}
        </div>
      ) : timeEntries.isError ? (
        <ErrorState
          title="Не удалось загрузить часы"
          message={errorText(timeEntries.error)}
          onRetry={() => void timeEntries.refetch()}
        />
      ) : (
        <>
          <div className={styles.summary}>
            <div className="ks-col" style={{ gap: 2 }}>
              <span className="ks-micro">Итого за неделю</span>
              <span className="ks-hero ks-nums" style={{ fontSize: 26 }}>
                {number(total, total % 1 === 0 ? 0 : 1)} ч
              </span>
              <span className="ks-xs">
                Норма {weekNorm} ч ·{' '}
                {total > weekNorm
                  ? `переработка ${number(total - weekNorm, 1)} ч`
                  : `до нормы ${number(Math.max(0, weekNorm - total), 1)} ч`}
              </span>
            </div>
            <div
              className={styles.progress}
              role="progressbar"
              aria-label="Часы за неделю к норме"
              aria-valuemin={0}
              aria-valuemax={weekNorm}
              aria-valuenow={Math.round(total)}
            >
              <span
                className={styles.progressFill}
                style={{ width: `${Math.min(100, (total / weekNorm) * 100)}%` }}
              />
            </div>
          </div>

          <div className={styles.grid}>
            {days.map((day) => {
              const hours = hoursByDate.get(day.iso) ?? 0
              const dayAbsence = (absences.data?.items ?? []).find(
                (absence) => day.iso >= absence.dateFrom && day.iso <= absence.dateTo,
              )
              const busy = pendingDate === day.iso
              const isFuture = day.iso > today
              return (
                <div
                  key={day.iso}
                  className={`${styles.day}${day.isToday ? ` ${styles.dayToday}` : ''}${day.isWeekend ? ` ${styles.dayWeekend}` : ''}`}
                >
                  <div className={styles.dayHead}>
                    <span className={styles.weekday}>
                      {day.weekday} <span className="ks-xs">{formatDateRu(day.iso, 'd MMM')}</span>
                    </span>
                    {hours > 0 ? (
                      <span className={`${styles.hours} ks-nums`}>{number(hours, hours % 1 === 0 ? 0 : 1)} ч</span>
                    ) : (
                      <span className={styles.hoursEmpty}>—</span>
                    )}
                  </div>

                  {dayAbsence ? (
                    <div className={styles.absence}>
                      <Badge tone={meta(ABSENCE_TYPES, dayAbsence.type).tone}>
                        {meta(ABSENCE_TYPES, dayAbsence.type).label}
                      </Badge>
                    </div>
                  ) : null}

                  {editingDate === day.iso ? (
                    <div className={styles.customRow}>
                      <label className="ks-visually-hidden" htmlFor={`hours-${day.iso}`}>
                        Часы за {day.iso}
                      </label>
                      <input
                        id={`hours-${day.iso}`}
                        className="ks-input"
                        style={{ minHeight: 32 }}
                        inputMode="decimal"
                        autoFocus
                        value={customHours}
                        onChange={(event) => setCustomHours(event.target.value)}
                        onKeyDown={(event) => {
                          if (event.key === 'Enter') {
                            const value = Number(customHours.replace(',', '.'))
                            if (Number.isFinite(value) && value >= 0 && value <= 24) save(day.iso, value)
                          }
                          if (event.key === 'Escape') setEditing(null)
                        }}
                      />
                      <Button
                        size="sm"
                        loading={busy}
                        disabled={!customHours}
                        onClick={() => {
                          const value = Number(customHours.replace(',', '.'))
                          if (Number.isFinite(value) && value >= 0 && value <= 24) save(day.iso, value)
                        }}
                      >
                        ОК
                      </Button>
                    </div>
                  ) : isFuture ? (
                    <div className={styles.futureNote}>Ввод — в день работы</div>
                  ) : (
                    <div className={styles.dayActions}>
                      <Button
                        variant={hours === normPerDay ? 'outline' : 'primary'}
                        size="sm"
                        block
                        loading={busy}
                        disabled={!has('timeentry.write') || isFuture}
                        title={isFuture ? 'Часы можно внести в день работы' : undefined}
                        onClick={() => save(day.iso, normPerDay)}
                      >
                        {normPerDay} ч
                      </Button>
                      <Button
                        variant="ghost"
                        size="sm"
                        aria-label={`Другое значение часов за ${formatDateRu(day.iso)}`}
                        disabled={isFuture}
                        onClick={() => {
                          setEditing({ date: day.iso, week, employee: employeeId })
                          setCustomHours(hours ? String(hours) : '')
                        }}
                      >
                        другое
                      </Button>
                    </div>
                  )}
                </div>
              )
            })}
          </div>

          <Card
            title="Отсутствия за неделю"
            actions={
              <span className="ks-xs">
                {absences.data?.total ?? 0} {plural(absences.data?.total ?? 0, 'запись', 'записи', 'записей')}
              </span>
            }
            tight
          >
            {absences.isLoading ? (
              <div className="ks-col" style={{ gap: 8, padding: 12 }} aria-busy>
                <Skeleton height={30} />
                <Skeleton height={30} />
              </div>
            ) : absences.isError ? (
              <ErrorState
                title="Не удалось загрузить отсутствия"
                message={errorText(absences.error)}
                onRetry={() => void absences.refetch()}
              />
            ) : (absences.data?.items ?? []).length === 0 ? (
              <EmptyState
                icon="◷"
                title="Отсутствий нет"
                description="Отпуск, больничный и прочее уменьшают доступную ёмкость и не считаются переработкой."
                action={
                  <Can permission="absence.write">
                    <Button variant="outline" size="sm" onClick={() => setAbsenceOpen(true)}>
                      Добавить отсутствие
                    </Button>
                  </Can>
                }
              />
            ) : (
              <ul className={styles.absenceList}>
                {(absences.data?.items ?? []).map((absence) => (
                  <li key={absence.id}>
                    <Badge tone={meta(ABSENCE_TYPES, absence.type).tone}>{meta(ABSENCE_TYPES, absence.type).label}</Badge>
                    <span className="ks-nums">{formatRangeRu(absence.dateFrom, absence.dateTo)}</span>
                    <span className="ks-grow" />
                    {has('absence.write') ? (
                      <Button
                        variant="ghost"
                        size="sm"
                        onClick={() =>
                          confirm.confirm({
                            title: 'Удалить отсутствие?',
                            description: `Запись «${meta(ABSENCE_TYPES, absence.type).label}» за ${formatRangeRu(absence.dateFrom, absence.dateTo)} будет удалена. Ёмкость пересчитается.`,
                            confirmLabel: 'Удалить',
                            danger: true,
                            onConfirm: () =>
                              deleteAbsence.mutate(absence.id, {
                                onSuccess: () => toast.push('Отсутствие удалено', 'success'),
                                onError: (error) => toast.push(errorText(error), 'error'),
                              }),
                          })
                        }
                      >
                        Удалить
                      </Button>
                    ) : null}
                  </li>
                ))}
              </ul>
            )}
          </Card>
        </>
      )}

      <p className="ks-xs">
        {timeEntries.data?.items.length
          ? `Записей за неделю: ${timeEntries.data.items.length}. Источник: ${meta(TIME_SOURCES, timeEntries.data.items[0]?.source ?? 'MANUAL').label.toLowerCase()}.`
          : 'Записей за неделю пока нет — нажмите «8 ч» на нужном дне.'}
        {mode === 'me'
          ? ' Сотрудник вводит свои часы; руководитель — команды; HR — любые.'
          : ` Вы вводите часы за ${targetName ?? 'сотрудника'} в пределах своей области видимости.`}
      </p>

      {absenceOpen && employeeId ? (
        <AbsenceDialog
          employeeId={mode === 'team' ? employeeId : undefined}
          defaultFrom={from}
          onClose={() => setAbsenceOpen(false)}
          onSubmit={(values) =>
            createAbsence.mutate(values, {
              onSuccess: () => {
                toast.push('Отсутствие добавлено', 'success')
                setAbsenceOpen(false)
              },
              onError: (error) => toast.push(errorText(error), 'error'),
            })
          }
          pending={createAbsence.isPending}
          error={createAbsence.isError ? errorText(createAbsence.error) : null}
        />
      ) : null}
      {confirm.node}
    </div>
  )
}

function AbsenceDialog({
  employeeId,
  defaultFrom,
  onClose,
  onSubmit,
  pending,
  error,
}: {
  employeeId?: string
  defaultFrom: string
  onClose: () => void
  onSubmit: (values: { employeeId?: string; dateFrom: string; dateTo: string; type: 'VACATION' | 'SICK' | 'OTHER' }) => void
  pending: boolean
  error: string | null
}) {
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<AbsenceForm>({
    resolver: zodResolver(absenceSchema),
    defaultValues: { dateFrom: defaultFrom, dateTo: defaultFrom, type: 'VACATION' },
  })

  const submit = handleSubmit((values) => onSubmit({ ...values, employeeId }))

  return (
    <Modal
      open
      onClose={onClose}
      title="Добавить отсутствие"
      description="Тип и диапазон дат. Причины и диагнозы не указываются — они не нужны для расчёта."
      footer={
        <>
          <Button type="button" variant="outline" onClick={onClose}>
            Отмена
          </Button>
          <Button type="submit" form="absence-form" loading={pending}>
            Сохранить
          </Button>
        </>
      }
    >
      <form id="absence-form" onSubmit={submit} noValidate className="ks-col" style={{ gap: 14 }}>
        <div className={styles.formRow}>
          <Field label="С даты" required htmlFor="absence-from" error={errors.dateFrom?.message}>
            <input id="absence-from" className="ks-input" type="date" autoFocus {...register('dateFrom')} />
          </Field>
          <Field label="По дату" required htmlFor="absence-to" error={errors.dateTo?.message}>
            <input id="absence-to" className="ks-input" type="date" {...register('dateTo')} />
          </Field>
        </div>
        <Field label="Тип" required htmlFor="absence-type" error={errors.type?.message}>
          <select id="absence-type" className="ks-select" {...register('type')}>
            {ABSENCE_LIST.map((code) => (
              <option key={code} value={code}>
                {meta(ABSENCE_TYPES, code).label}
              </option>
            ))}
          </select>
        </Field>
        {error ? (
          <div className="ks-banner ks-banner--danger" role="alert">
            {error}
          </div>
        ) : null}
      </form>
    </Modal>
  )
}
