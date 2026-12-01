import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { ApiError } from '@/api/client'
import { useAuth } from '@/app/auth'
import {
  useCancelOneOnOne,
  useCompleteOneOnOne,
  useCreateOneOnOne,
  useEmployees,
  useOneOnOnes,
  useUpdateOneOnOne,
} from '@/api/hooks'
import type { OneOnOneDto } from '@/api/types'
import {
  Badge,
  Button,
  Card,
  EmptyState,
  EnumBadge,
  ErrorState,
  Field,
  LinkButton,
  Modal,
  PageHeader,
  Segmented,
  TableSkeleton,
} from '@/design/ui'
import { ONE_ON_ONE_STATUSES, formatDate, plural } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import { enumParam, useUrlState } from '@/shared/url'
import { toIso } from '@/shared/dates'
import styles from './OneOnOnesPage.module.css'

const SCOPES = ['mine', 'team'] as const

/** UX-MG-3 / FR-1ON1-1…5: встречи 1:1 — назначение, «состоялась», отмена и заметки автора. */
export function OneOnOnesPage() {
  const { me, has } = useAuth()
  const { params, update } = useUrlState()

  const canManage = has('oneonone.manage')
  const teamScopeAvailable = canManage && has('employee.read', 'TEAM')
  const scope = enumParam(params, 'scope', SCOPES, teamScopeAvailable ? 'team' : 'mine')
  const meetingId = params.get('id')

  const meetings = useOneOnOnes({ scope })
  const employees = useEmployees({ size: 100, status: 'ACTIVE' }, canManage)
  const rows = meetings.data?.items ?? []

  const [createOpen, setCreateOpen] = useState(false)
  const [completeTarget, setCompleteTarget] = useState<OneOnOneDto | null>(null)
  const [cancelTarget, setCancelTarget] = useState<OneOnOneDto | null>(null)

  const selected = useMemo(() => rows.find((meeting) => meeting.id === meetingId) ?? null, [rows, meetingId])

  const unavailable = meetings.isError && meetings.error instanceof ApiError && meetings.error.status === 404
  const upcoming = rows.filter((meeting) => meeting.status === 'PLANNED').length
  const missed = rows.filter((meeting) => meeting.status === 'MISSED').length

  const openMeeting = (id: string) => update({ id })

  return (
    <div className={styles.page}>
      <PageHeader
        title="Встречи 1:1"
        subtitle="Регулярные разговоры руководителя с сотрудником. Заметки к встрече видит только её автор; HR доступны факт, дата и статус."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Встречи 1:1' }]}
        badge={
          <Badge tone="outline">
            {rows.length ? `${rows.length} ${plural(rows.length, 'встреча', 'встречи', 'встреч')}` : 'Нет встреч'}
          </Badge>
        }
        actions={
          canManage ? (
            <Button size="sm" onClick={() => setCreateOpen(true)}>
              Назначить встречу
            </Button>
          ) : null
        }
      />

      <Card tight>
        <div className={styles.toolbar}>
          {teamScopeAvailable ? (
            <Segmented
              label="Область встреч"
              items={[
                { id: 'team', label: 'Команда' },
                { id: 'mine', label: 'Мои' },
              ]}
              value={scope}
              onChange={(value) => update({ scope: value === 'team' ? null : value, id: null })}
            />
          ) : (
            <span className="ks-xs">Здесь только ваши встречи: дата, статус и тема.</span>
          )}
          <span className="ks-xs">
            Запланировано: {upcoming} · пропущено: {missed}
          </span>
        </div>

        {meetings.isLoading ? (
          <TableSkeleton rows={5} />
        ) : unavailable ? (
          <EmptyState
            icon="⇄"
            title="Раздел пока недоступен"
            description="Сервер ещё не отдаёт встречи 1:1. Как только модуль будет включён, здесь появятся даты, статусы и заметки — без демонстрационных данных."
            action={
              <LinkButton to="/" variant="outline" size="sm">
                Вернуться в «Мою очередь»
              </LinkButton>
            }
          />
        ) : meetings.isError ? (
          <ErrorState
            title="Не удалось загрузить встречи"
            message={errorText(meetings.error)}
            onRetry={() => void meetings.refetch()}
          />
        ) : rows.length === 0 ? (
          <EmptyState
            icon="⇄"
            title={scope === 'team' ? 'Встреч в команде пока нет' : 'У вас пока нет встреч'}
            description={
              canManage
                ? 'Назначьте первую встречу: дата, время и тема. После встречи отметьте «Состоялась» и запишите заметки.'
                : 'Когда руководитель назначит встречу, она появится здесь и придёт уведомление.'
            }
            action={
              canManage ? (
                <Button size="sm" onClick={() => setCreateOpen(true)}>
                  Назначить встречу
                </Button>
              ) : null
            }
          />
        ) : (
          <div className="ks-table-wrap">
            <table className="ks-table" aria-label="Встречи 1:1">
              <caption className="ks-visually-hidden">
                Встречи: {rows.length} {plural(rows.length, 'запись', 'записи', 'записей')}
              </caption>
              <thead>
                <tr>
                  <th scope="col">Когда</th>
                  <th scope="col">Сотрудник</th>
                  <th scope="col">Тема</th>
                  <th scope="col">Статус</th>
                  <th scope="col">Организатор</th>
                  <th scope="col" />
                </tr>
              </thead>
              <tbody>
                {rows.map((meeting) => {
                  const isOrganizer = meeting.organizerId === me?.user.employeeId
                  return (
                    <tr
                      key={meeting.id}
                      className={`${styles.row} ${meeting.status === 'MISSED' ? styles.missed : ''}`}
                      onClick={() => openMeeting(meeting.id)}
                    >
                      <td>
                        <div className={styles.when}>
                          <Link
                            to={`/one-on-ones?id=${meeting.id}`}
                            onClick={(event) => event.stopPropagation()}
                            className="ks-nums"
                          >
                            {formatDate(meeting.scheduledAt, true)}
                          </Link>
                          {meeting.lateConfirmed ? (
                            <span className="ks-xs">подтверждена позже</span>
                          ) : null}
                        </div>
                      </td>
                      <td>{meeting.employeeName ?? 'Сотрудник'}</td>
                      <td>
                        <div className={styles.topic}>
                          <span className={styles.topicTitle}>{meeting.topic || 'Без темы'}</span>
                          {meeting.status === 'COMPLETED' && meeting.notes !== undefined ? (
                            <span className={styles.topicMeta}>
                              {meeting.notes ? 'есть заметки автора' : 'заметок нет'}
                            </span>
                          ) : null}
                        </div>
                      </td>
                      <td>
                        <EnumBadge dictionary={ONE_ON_ONE_STATUSES} code={meeting.status} />
                      </td>
                      <td>{meeting.organizerName ?? (isOrganizer ? 'Вы' : '—')}</td>
                      <td>
                        <div className={styles.actions}>
                          {canManage && isOrganizer && (meeting.status === 'PLANNED' || meeting.status === 'MISSED') ? (
                            <Button
                              size="sm"
                              variant="outline"
                              onClick={(event) => {
                                event.stopPropagation()
                                setCompleteTarget(meeting)
                              }}
                            >
                              Состоялась
                            </Button>
                          ) : null}
                          {canManage && isOrganizer && meeting.status === 'PLANNED' ? (
                            <Button
                              size="sm"
                              variant="ghost"
                              onClick={(event) => {
                                event.stopPropagation()
                                setCancelTarget(meeting)
                              }}
                            >
                              Отменить
                            </Button>
                          ) : null}
                          {meeting.status === 'COMPLETED' && has('action.propose') ? (
                            <Link
                              to={`/actions/new?employee=${meeting.employeeId}`}
                              className="ks-btn ks-btn--outline ks-btn--sm"
                              onClick={(event) => event.stopPropagation()}
                            >
                              Предложить действие
                            </Link>
                          ) : null}
                        </div>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <p className="ks-xs">
        Пропущенная встреча ставится автоматически, если прошло 7 дней и были оба напоминания. Отметка «Состоялась»
        в течение 14 дней снимает её и помечает запись как подтверждённую позже.
      </p>

      {createOpen ? (
        <CreateMeetingDialog
          employees={(employees.data?.items ?? []).map((employee) => ({ id: employee.id, name: employee.fullName }))}
          onClose={() => setCreateOpen(false)}
        />
      ) : null}

      {completeTarget ? (
        <CompleteDialog
          meeting={completeTarget}
          onClose={() => setCompleteTarget(null)}
          onDone={() => {
            setCompleteTarget(null)
            update({ id: completeTarget.id })
          }}
        />
      ) : null}

      {cancelTarget ? <CancelDialog meeting={cancelTarget} onClose={() => setCancelTarget(null)} /> : null}

      {selected ? (
        <MeetingDrawer
          meeting={selected}
          isOrganizer={selected.organizerId === me?.user.employeeId}
          canManage={canManage}
          canPropose={has('action.propose')}
          onClose={() => update({ id: null })}
          onComplete={() => setCompleteTarget(selected)}
          onCancel={() => setCancelTarget(selected)}
        />
      ) : null}
    </div>
  )
}

/* ----------------------------- Диалог создания ----------------------------- */

function CreateMeetingDialog({
  employees,
  onClose,
}: {
  employees: { id: string; name: string }[]
  onClose: () => void
}) {
  const create = useCreateOneOnOne()
  const [employeeId, setEmployeeId] = useState('')
  const [date, setDate] = useState(toIso(new Date()))
  const [time, setTime] = useState('10:00')
  const [topic, setTopic] = useState('')
  const [error, setError] = useState<string | null>(null)

  const submit = async () => {
    if (!employeeId) {
      setError('Выберите сотрудника.')
      return
    }
    if (!date || !time) {
      setError('Укажите дату и время встречи.')
      return
    }
    const scheduledAt = new Date(`${date}T${time}:00`)
    if (Number.isNaN(scheduledAt.getTime())) {
      setError('Не удалось разобрать дату и время.')
      return
    }
    setError(null)
    try {
      await create.mutateAsync({ employeeId, scheduledAt: scheduledAt.toISOString(), topic: topic.trim() || undefined })
      onClose()
    } catch (cause) {
      setError(errorText(cause))
    }
  }

  return (
    <Modal
      open
      onClose={onClose}
      title="Назначить встречу 1:1"
      description="Сотрудник получит уведомление со ссылкой на встречу."
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={create.isPending}>
            Отмена
          </Button>
          <Button onClick={() => void submit()} loading={create.isPending}>
            Назначить
          </Button>
        </>
      }
    >
      <form
        className="ks-col"
        style={{ gap: 12 }}
        noValidate
        onSubmit={(event) => {
          event.preventDefault()
          void submit()
        }}
      >
        <Field label="Сотрудник" required htmlFor="meeting-employee">
          <select
            id="meeting-employee"
            className="ks-select"
            value={employeeId}
            onChange={(event) => setEmployeeId(event.target.value)}
          >
            <option value="">Выберите сотрудника</option>
            {employees.map((employee) => (
              <option key={employee.id} value={employee.id}>
                {employee.name}
              </option>
            ))}
          </select>
        </Field>

        <div className={styles.formRow}>
          <Field label="Дата" required htmlFor="meeting-date">
            <input
              id="meeting-date"
              className="ks-input"
              type="date"
              value={date}
              onChange={(event) => setDate(event.target.value)}
            />
          </Field>
          <Field label="Время" required htmlFor="meeting-time">
            <input
              id="meeting-time"
              className="ks-input"
              type="time"
              value={time}
              onChange={(event) => setTime(event.target.value)}
            />
          </Field>
        </div>

        <Field label="Тема" htmlFor="meeting-topic" hint="Необязательно: о чём хотите поговорить">
          <input
            id="meeting-topic"
            className="ks-input"
            maxLength={200}
            value={topic}
            onChange={(event) => setTopic(event.target.value)}
          />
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

/* ---------------------------- Завершение встречи ---------------------------- */

function CompleteDialog({
  meeting,
  onClose,
  onDone,
}: {
  meeting: OneOnOneDto
  onClose: () => void
  onDone: () => void
}) {
  const complete = useCompleteOneOnOne(meeting.id)
  const [notes, setNotes] = useState(meeting.notes ?? '')
  const [error, setError] = useState<string | null>(null)

  const submit = async () => {
    if (notes.length > 2000) {
      setError('Заметки — не длиннее 2000 символов.')
      return
    }
    setError(null)
    try {
      await complete.mutateAsync({ notes: notes.trim() || undefined })
      onDone()
    } catch (cause) {
      setError(errorText(cause))
    }
  }

  return (
    <Modal
      open
      onClose={onClose}
      title="Отметить, что встреча состоялась"
      description="Заметки видит только автор встречи. HR доступны факт, дата и статус."
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={complete.isPending}>
            Отмена
          </Button>
          <Button onClick={() => void submit()} loading={complete.isPending}>
            Состоялась
          </Button>
        </>
      }
    >
      <form
        className="ks-col"
        style={{ gap: 12 }}
        noValidate
        onSubmit={(event) => {
          event.preventDefault()
          void submit()
        }}
      >
        <p className="ks-xs" style={{ margin: 0 }}>
          {meeting.employeeName ?? 'Сотрудник'} · {formatDate(meeting.scheduledAt, true)}
        </p>
        <Field label="Заметки" htmlFor="meeting-notes" hint="До 2000 символов, видит только автор встречи">
          <textarea
            id="meeting-notes"
            className="ks-textarea"
            rows={5}
            maxLength={2000}
            value={notes}
            onChange={(event) => setNotes(event.target.value)}
          />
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

/* ------------------------------ Отмена встречи ------------------------------ */

function CancelDialog({ meeting, onClose }: { meeting: OneOnOneDto; onClose: () => void }) {
  const cancel = useCancelOneOnOne(meeting.id)
  const [comment, setComment] = useState('')
  const [error, setError] = useState<string | null>(null)

  const submit = async () => {
    if (comment.trim().length < 3) {
      setError('Комментарий обязателен: коротко объясните причину отмены.')
      return
    }
    setError(null)
    try {
      await cancel.mutateAsync({ comment: comment.trim() })
      onClose()
    } catch (cause) {
      setError(errorText(cause))
    }
  }

  return (
    <Modal
      open
      onClose={onClose}
      title="Отменить встречу"
      description="Отменённая встреча не учитывается в признаке «пропущенные 1:1»."
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={cancel.isPending}>
            Не отменять
          </Button>
          <Button variant="danger" onClick={() => void submit()} loading={cancel.isPending}>
            Отменить встречу
          </Button>
        </>
      }
    >
      <form
        className="ks-col"
        style={{ gap: 12 }}
        noValidate
        onSubmit={(event) => {
          event.preventDefault()
          void submit()
        }}
      >
        <p className="ks-xs" style={{ margin: 0 }}>
          {meeting.employeeName ?? 'Сотрудник'} · {formatDate(meeting.scheduledAt, true)}
        </p>
        <Field label="Комментарий" required htmlFor="meeting-cancel-comment" error={error ?? undefined}>
          <textarea
            id="meeting-cancel-comment"
            className="ks-textarea"
            rows={4}
            maxLength={1000}
            value={comment}
            onChange={(event) => setComment(event.target.value)}
          />
        </Field>
      </form>
    </Modal>
  )
}

/* -------------------------------- Drawer --------------------------------- */

function MeetingDrawer({
  meeting,
  isOrganizer,
  canManage,
  canPropose,
  onClose,
  onComplete,
  onCancel,
}: {
  meeting: OneOnOneDto
  isOrganizer: boolean
  canManage: boolean
  canPropose: boolean
  onClose: () => void
  onComplete: () => void
  onCancel: () => void
}) {
  const update = useUpdateOneOnOne(meeting.id)
  const [notes, setNotes] = useState(meeting.notes ?? '')
  const [error, setError] = useState<string | null>(null)

  const saveNotes = async () => {
    if (notes.length > 2000) {
      setError('Заметки — не длиннее 2000 символов.')
      return
    }
    setError(null)
    try {
      await update.mutateAsync({ notes })
      onClose()
    } catch (cause) {
      setError(errorText(cause))
    }
  }

  return (
    <Modal
      open
      onClose={onClose}
      variant="drawer"
      title="Встреча 1:1"
      description={`${meeting.employeeName ?? 'Сотрудник'} · ${formatDate(meeting.scheduledAt, true)}`}
      footer={
        <div className={styles.dialogFooter}>
          <Button variant="outline" onClick={onClose}>
            Закрыть
          </Button>
          {canManage && isOrganizer && meeting.status === 'PLANNED' ? (
            <Button variant="danger" onClick={onCancel}>
              Отменить
            </Button>
          ) : null}
          {canManage && isOrganizer && (meeting.status === 'PLANNED' || meeting.status === 'MISSED') ? (
            <Button onClick={onComplete}>Состоялась</Button>
          ) : null}
        </div>
      }
    >
      <div className="ks-col" style={{ gap: 16 }}>
        <dl className={styles.metaList}>
          <dt className={styles.metaTerm}>Статус</dt>
          <dd style={{ margin: 0 }}>
            <EnumBadge dictionary={ONE_ON_ONE_STATUSES} code={meeting.status} />
            {meeting.lateConfirmed ? <span className="ks-xs"> · подтверждена позже</span> : null}
          </dd>
          <dt className={styles.metaTerm}>Тема</dt>
          <dd style={{ margin: 0 }}>{meeting.topic || 'Без темы'}</dd>
          <dt className={styles.metaTerm}>Организатор</dt>
          <dd style={{ margin: 0 }}>{meeting.organizerName ?? (isOrganizer ? 'Вы' : '—')}</dd>
        </dl>

        {isOrganizer ? (
          <div className="ks-col" style={{ gap: 8 }}>
            <Field
              label="Заметки"
              htmlFor="meeting-drawer-notes"
              hint="Видит только автор встречи. HR — только факт, дату и статус."
            >
              <textarea
                id="meeting-drawer-notes"
                className="ks-textarea"
                rows={6}
                maxLength={2000}
                value={notes}
                onChange={(event) => setNotes(event.target.value)}
              />
            </Field>
            {error ? (
              <div className="ks-banner ks-banner--danger" role="alert">
                {error}
              </div>
            ) : null}
            <div className="ks-row" style={{ gap: 8 }}>
              <Button size="sm" variant="outline" loading={update.isPending} onClick={() => void saveNotes()}>
                Сохранить заметки
              </Button>
              <span className="ks-xs">{notes.length} / 2000</span>
            </div>
          </div>
        ) : (
          <div className={styles.hint}>
            Заметки к встрече видит только её автор. Здесь доступны дата, тема и статус.
          </div>
        )}

        {meeting.status === 'COMPLETED' && canPropose ? (
          <div>
            <Link to={`/actions/new?employee=${meeting.employeeId}`} className="ks-btn ks-btn--outline ks-btn--sm">
              Предложить действие по итогам встречи
            </Link>
          </div>
        ) : null}
      </div>
    </Modal>
  )
}
