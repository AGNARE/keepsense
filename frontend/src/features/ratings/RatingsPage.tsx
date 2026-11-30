import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '@/app/auth'
import { useEmployees, useRatings, useSaveRatings } from '@/api/hooks'
import type { RatingInput } from '@/api/types'
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  LinkButton,
  PageHeader,
  Skeleton,
  useToast,
} from '@/design/ui'
import { monthLabel, monthOptions, monthPeriod } from '@/shared/dates'
import { errorText } from '@/shared/errors'
import { plural } from '@/shared/enums'
import { enumParam, useUrlState } from '@/shared/url'
import styles from './RatingsPage.module.css'

interface Draft {
  rating: number | null
  comment: string
}

/** UX-MG-4 / FR-SIG-4: оценка команды за месяц, пакетное сохранение. Период — в URL. */
export function RatingsPage() {
  const { has } = useAuth()
  const { params, update } = useUrlState()
  const periods = useMemo(() => monthOptions(12), [])
  const period = enumParam(params, 'period', periods, monthPeriod())

  const employees = useEmployees({ size: 100, status: 'ACTIVE' })
  const ratings = useRatings(period, has('rating.write'))
  const save = useSaveRatings()
  const toast = useToast()
  const [draft, setDraft] = useState<Record<string, Draft>>({})

  useEffect(() => {
    if (!employees.data) return
    const next: Record<string, Draft> = {}
    employees.data.items.forEach((employee) => {
      const existing = ratings.data?.find((rating) => rating.employeeId === employee.id)
      next[employee.id] = { rating: existing?.rating ?? null, comment: existing?.comment ?? '' }
    })
    setDraft(next)
  }, [employees.data, ratings.data])

  const items = employees.data?.items ?? []
  const ratedCount = Object.values(draft).filter((item) => item.rating !== null).length
  const pendingRatings: RatingInput[] = Object.entries(draft)
    .filter(([, value]) => value.rating !== null)
    .map(([employeeId, value]) => ({ employeeId, rating: value.rating, comment: value.comment.trim() || undefined }))

  const setRating = (employeeId: string, rating: number) => {
    setDraft((current) => ({
      ...current,
      [employeeId]: { rating: current[employeeId]?.rating === rating ? null : rating, comment: current[employeeId]?.comment ?? '' },
    }))
  }

  const setComment = (employeeId: string, comment: string) => {
    setDraft((current) => ({
      ...current,
      [employeeId]: { rating: current[employeeId]?.rating ?? null, comment },
    }))
  }

  const submit = () => {
    if (!pendingRatings.length) return
    save.mutate(
      { period, items: pendingRatings },
      {
        onSuccess: () => toast.push(`Оценки за ${monthLabel(period)} сохранены`, 'success'),
        onError: (error) => toast.push(errorText(error), 'error'),
      },
    )
  }

  if (!has('rating.write')) {
    return (
      <EmptyState
        icon="★"
        title="Оценка доступна руководителю"
        description="Оценку за месяц выставляет руководитель сотрудника. HR видит KPI и историю оценки в карточке сотрудника."
        action={<LinkButton to="/people" variant="outline">К списку людей</LinkButton>}
      />
    )
  }

  return (
    <div className={styles.page}>
      <PageHeader
        title="Оценка за месяц"
        subtitle="Одна оценка 1–5 на сотрудника в месяц. Комментарий опционален. Без оценки KPI считается по срокам и переоткрытиям, веса пересчитываются."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Оценка за месяц' }]}
        badge={
          <Badge tone={ratedCount === items.length && items.length > 0 ? 'ok' : 'warn'}>
            {ratedCount} из {items.length}
          </Badge>
        }
        actions={
          <select
            className="ks-select"
            style={{ width: 200, minHeight: 34 }}
            value={period}
            aria-label="Период оценки"
            onChange={(event) => update({ period: event.target.value })}
          >
            {periods.map((value) => (
              <option key={value} value={value}>
                {monthLabel(value)}
              </option>
            ))}
          </select>
        }
      />

      {employees.isLoading ? (
        <Card>
          <div className="ks-col" style={{ gap: 10 }} aria-busy>
            {[0, 1, 2, 3].map((index) => (
              <Skeleton key={index} height={52} />
            ))}
          </div>
        </Card>
      ) : employees.isError ? (
        <ErrorState
          title="Не удалось загрузить команду"
          message={errorText(employees.error)}
          onRetry={() => void employees.refetch()}
        />
      ) : items.length === 0 ? (
        <EmptyState
          icon="★"
          title="В команде пока никого нет"
          description="Оценка выставляется сотрудникам вашей команды. Состав команды определяется полем «Руководитель» в карточке сотрудника."
          action={
            <Link to="/people?scope=team">
              <Button variant="outline" size="sm">
                Моя команда
              </Button>
            </Link>
          }
        />
      ) : (
        <Card tight>
          {ratings.isError ? (
            <div className="ks-banner ks-banner--warn" style={{ margin: 12 }}>
              Ранее сохранённые оценки за этот месяц не загрузились: {errorText(ratings.error)}. Новые оценки можно
              сохранить — сервер применит их к месяцу {monthLabel(period)}.
            </div>
          ) : null}

          <div className={styles.list} role="group" aria-label={`Оценки команды за ${monthLabel(period)}`}>
            {items.map((employee) => {
              const value = draft[employee.id] ?? { rating: null, comment: '' }
              return (
                <div key={employee.id} className={styles.row}>
                  <div className={styles.person}>
                    <Link to={`/people/${employee.id}?tab=ratings`} className={styles.name}>
                      {employee.fullName}
                    </Link>
                    <span className="ks-xs">
                      {employee.position ?? 'Должность не указана'}
                      {employee.managerName ? ` · руководитель: ${employee.managerName}` : ''}
                    </span>
                  </div>

                  <div className={styles.stars} role="group" aria-label={`Оценка: ${employee.fullName}`}>
                    {[1, 2, 3, 4, 5].map((score) => (
                      <button
                        key={score}
                        type="button"
                        className={`${styles.star}${value.rating !== null && score <= value.rating ? ` ${styles.starOn}` : ''}`}
                        aria-label={`Оценка ${score} из 5`}
                        aria-pressed={value.rating === score}
                        onClick={() => setRating(employee.id, score)}
                      >
                        ★
                      </button>
                    ))}
                    <span className={styles.score}>{value.rating ?? '—'}</span>
                  </div>

                  <input
                    className="ks-input"
                    style={{ minHeight: 32, maxWidth: 420 }}
                    placeholder="Комментарий (необязательно)"
                    aria-label={`Комментарий к оценке: ${employee.fullName}`}
                    maxLength={500}
                    value={value.comment}
                    onChange={(event) => setComment(employee.id, event.target.value)}
                  />
                </div>
              )
            })}
          </div>

          <div className={styles.footer}>
            <span className="ks-xs">
              Оценено {ratedCount} из {items.length} {plural(items.length, 'сотрудник', 'сотрудника', 'сотрудников')}. Оценку
              видит руководитель и HR; сотрудник её не видит.
            </span>
            <div className="ks-row" style={{ gap: 8 }}>
              {save.isError ? <span className="ks-xs" style={{ color: 'var(--danger)' }}>{errorText(save.error)}</span> : null}
              <Button disabled={!pendingRatings.length} loading={save.isPending} onClick={submit}>
                Сохранить все
              </Button>
            </div>
          </div>
        </Card>
      )}
    </div>
  )
}
