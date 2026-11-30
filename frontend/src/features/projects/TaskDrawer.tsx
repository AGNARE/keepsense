import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { ApiError } from '@/api/client'
import { useAuth } from '@/app/auth'
import {
  useArchiveTask,
  useChangeTaskStatus,
  useEmployees,
  useTask,
  useUpdateTask,
} from '@/api/hooks'
import type { TaskDto, TaskEventDto, TaskStatus } from '@/api/types'
import {
  Badge,
  Button,
  EmptyState,
  ErrorState,
  Field,
  LinkButton,
  Modal,
  Skeleton,
  useToast,
} from '@/design/ui'
import {
  PRIORITIES,
  TASK_EVENT_TYPES,
  TASK_STATUSES,
  formatDate,
  meta,
  plural,
} from '@/shared/enums'
import { CONFLICT_MESSAGE, FORBIDDEN_MESSAGE, errorText, isConflict, isForbidden } from '@/shared/errors'
import { formatDateRu } from '@/shared/dates'
import styles from './TaskDrawer.module.css'

const PRIORITY_LIST = ['LOW', 'NORMAL', 'HIGH', 'CRITICAL'] as const
const STATUS_LIST: TaskStatus[] = ['TODO', 'IN_PROGRESS', 'REVIEW', 'DONE']

const editSchema = z.object({
  title: z.string().trim().min(2, 'Название — минимум 2 символа').max(200, 'Не длиннее 200 символов'),
  description: z.string().max(4000, 'Не длиннее 4000 символов'),
  assigneeId: z.string(),
  priority: z.enum(PRIORITY_LIST),
  estimateHours: z.string().refine((value) => {
    if (!value) return true
    const numeric = Number(value)
    return Number.isFinite(numeric) && numeric >= 0.5 && numeric <= 200
  }, 'Оценка от 0,5 до 200 часов'),
  plannedStart: z.string(),
  dueDate: z.string(),
})

type EditForm = z.infer<typeof editSchema>

/** UX-PR-4 / FR-PRJ-9: карточка задачи — drawer по постоянному адресу, не модалка без адреса. */
export function TaskDrawer() {
  const { id: projectId, tid } = useParams<{ id: string; tid: string }>()
  const navigate = useNavigate()
  const { has, scopeOf, me } = useAuth()
  const toast = useToast()
  const taskQuery = useTask(tid)

  const close = () => {
    if (projectId) navigate(`/projects/${projectId}`)
    else navigate('/projects')
  }

  return (
    <Modal
      open
      onClose={close}
      variant="drawer"
      title={taskQuery.data?.task.title ?? 'Задача'}
      description={
        taskQuery.data
          ? `${taskQuery.data.task.projectName ?? 'Проект'} · обновлено ${formatDate(taskQuery.data.task.updatedAt, true)}`
          : 'Карточка задачи'
      }
    >
      {taskQuery.isLoading ? (
        <div className="ks-col" style={{ gap: 12 }} aria-busy>
          <Skeleton height={22} width={200} />
          <Skeleton height={220} />
          <Skeleton height={120} />
        </div>
      ) : taskQuery.isError ? (
        taskQuery.error instanceof ApiError && taskQuery.error.status === 404 ? (
          <EmptyState
            icon="⌕"
            title="Задача не найдена"
            description="Возможно, задача удалена или ссылка устарела. Вернитесь к доске проекта."
            action={
              <LinkButton to={projectId ? `/projects/${projectId}` : '/projects'} variant="outline">
                К доске проекта
              </LinkButton>
            }
          />
        ) : (
          <ErrorState
            title="Не удалось открыть задачу"
            message={isForbidden(taskQuery.error) ? FORBIDDEN_MESSAGE : errorText(taskQuery.error)}
            onRetry={() => void taskQuery.refetch()}
          />
        )
      ) : taskQuery.data ? (
        <TaskDetail
          task={taskQuery.data.task}
          history={taskQuery.data.history}
          canWrite={has('task.write')}
          scope={scopeOf('task.write')}
          selfEmployeeId={me?.user.employeeId}
          onClose={close}
          onRefresh={() => void taskQuery.refetch()}
          onToast={(message, tone) => toast.push(message, tone)}
        />
      ) : null}
    </Modal>
  )
}

function TaskDetail({
  task,
  history,
  canWrite,
  scope,
  selfEmployeeId,
  onClose,
  onRefresh,
  onToast,
}: {
  task: TaskDto
  history: TaskEventDto[]
  canWrite: boolean
  scope: 'ALL' | 'TEAM' | 'SELF' | null
  selfEmployeeId?: string
  onClose: () => void
  onRefresh: () => void
  onToast: (message: string, tone: 'success' | 'error' | 'info') => void
}) {
  const update = useUpdateTask(task.id)
  const changeStatus = useChangeTaskStatus()
  const archive = useArchiveTask(task.id)
  const ownTask = Boolean(selfEmployeeId) && task.assigneeId === selfEmployeeId
  const canEditAll = canWrite && scope !== 'SELF'
  const canEdit = canWrite && (canEditAll || ownTask)
  const employees = useEmployees({ size: 100, status: 'ACTIVE' }, canEditAll)
  const [conflict, setConflict] = useState(false)
  const [archiveArmed, setArchiveArmed] = useState(false)
  const [submitError, setSubmitError] = useState<string | null>(null)

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isDirty, isSubmitting },
  } = useForm<EditForm>({
    resolver: zodResolver(editSchema),
    defaultValues: toForm(task),
  })

  useEffect(() => {
    reset(toForm(task))
  }, [task, reset])

  const submit = handleSubmit(async (values) => {
    setSubmitError(null)
    setConflict(false)
    try {
      await update.mutateAsync({
        ...(canEditAll
          ? {
              title: values.title.trim(),
              assigneeId: values.assigneeId || null,
              priority: values.priority,
              estimateHours: values.estimateHours ? Number(values.estimateHours) : null,
              plannedStart: values.plannedStart || null,
              dueDate: values.dueDate || null,
            }
          : {}),
        description: values.description.trim(),
        version: task.version,
      })
      onToast('Задача сохранена', 'success')
    } catch (error) {
      if (isConflict(error)) setConflict(true)
      else setSubmitError(errorText(error))
    }
  })

  const changeStatusTo = (status: TaskStatus) => {
    if (status === task.status) return
    changeStatus.mutate(
      { taskId: task.id, status, version: task.version },
      {
        onSuccess: () => onToast(`Статус: ${meta(TASK_STATUSES, status).label.toLowerCase()}`, 'success'),
        onError: (error) => {
          if (isConflict(error)) setConflict(true)
          else onToast(errorText(error), 'error')
        },
      },
    )
  }

  const reopen = task.status === 'DONE'

  return (
    <div className="ks-col" style={{ gap: 18 }}>
      <div className={styles.topMeta}>
        <Badge tone={meta(TASK_STATUSES, task.status).tone}>{meta(TASK_STATUSES, task.status).label}</Badge>
        <Badge tone={meta(PRIORITIES, task.priority).tone}>{meta(PRIORITIES, task.priority).label}</Badge>
        {task.overdue ? <Badge tone="danger">срок истёк</Badge> : null}
        {task.reopenCount ? (
          <Badge tone="warn">
            {task.reopenCount} {plural(task.reopenCount, 'переоткрытие', 'переоткрытия', 'переоткрытий')}
          </Badge>
        ) : null}
        {task.archivedAt ? <Badge tone="neutral">в архиве</Badge> : null}
        <span className="ks-grow" />
        <Link to={`/projects/${task.projectId}`} className="ks-xs">
          К доске проекта
        </Link>
      </div>

      {conflict ? (
        <div className="ks-banner ks-banner--warn" role="alert">
          <div className="ks-col" style={{ gap: 8 }}>
            <span>{CONFLICT_MESSAGE}</span>
            <div className="ks-row">
              <Button
                variant="outline"
                size="sm"
                onClick={() => {
                  setConflict(false)
                  onRefresh()
                }}
              >
                Обновить карточку
              </Button>
            </div>
          </div>
        </div>
      ) : null}

      <section className={styles.section}>
        <h3 className="ks-h3">Статус</h3>
        <div className={styles.statusRow}>
          {STATUS_LIST.map((status) => (
            <button
              key={status}
              type="button"
              className={`${styles.statusButton}${task.status === status ? ` ${styles.statusActive}` : ''}`}
              aria-pressed={task.status === status}
              disabled={!canEdit || changeStatus.isPending}
              onClick={() => changeStatusTo(status)}
            >
              {meta(TASK_STATUSES, status).label}
            </button>
          ))}
        </div>
        {reopen ? (
          <p className="ks-xs">
            Задача уже выполнена. Любой возврат из «Готово» считается переоткрытием и попадёт в историю и KPI.
          </p>
        ) : (
          <p className="ks-xs">Переход разрешён в любую сторону — каждое изменение записывается в историю.</p>
        )}
        {!canEdit ? <p className="ks-xs">Менять задачу может руководитель проекта или HR.</p> : null}
      </section>

      <form onSubmit={submit} noValidate className="ks-col" style={{ gap: 12 }}>
        <section className={styles.section}>
          <h3 className="ks-h3">Поля задачи</h3>
          <div className="ks-col" style={{ gap: 12 }}>
            <Field label="Название" required htmlFor="drawer-title" error={errors.title?.message}>
              <input id="drawer-title" className="ks-input" disabled={!canEditAll} {...register('title')} />
            </Field>
            <Field label="Описание" htmlFor="drawer-description" error={errors.description?.message}>
              <textarea id="drawer-description" className="ks-textarea" rows={5} disabled={!canEdit} {...register('description')} />
            </Field>
            <div className={styles.formRow}>
              <Field label="Исполнитель" htmlFor="drawer-assignee" hint={canEditAll ? undefined : 'Меняет руководитель проекта'}>
                <select id="drawer-assignee" className="ks-select" disabled={!canEditAll} {...register('assigneeId')}>
                  <option value="">Без исполнителя</option>
                  {task.assigneeId ? (
                    <option value={task.assigneeId}>{task.assigneeName ?? 'Текущий исполнитель'}</option>
                  ) : null}
                  {(employees.data?.items ?? [])
                    .filter((employee) => employee.id !== task.assigneeId)
                    .map((employee) => (
                      <option key={employee.id} value={employee.id}>
                        {employee.fullName}
                      </option>
                    ))}
                </select>
              </Field>
              <Field label="Приоритет" htmlFor="drawer-priority">
                <select id="drawer-priority" className="ks-select" disabled={!canEditAll} {...register('priority')}>
                  {PRIORITY_LIST.map((code) => (
                    <option key={code} value={code}>
                      {meta(PRIORITIES, code).label}
                    </option>
                  ))}
                </select>
              </Field>
              <Field label="Оценка, часы" htmlFor="drawer-estimate" error={errors.estimateHours?.message}>
                <input
                  id="drawer-estimate"
                  className="ks-input"
                  inputMode="decimal"
                  disabled={!canEditAll}
                  {...register('estimateHours')}
                />
              </Field>
            </div>
            <div className={styles.formRow}>
              <Field label="Плановое начало" htmlFor="drawer-start">
                <input id="drawer-start" className="ks-input" type="date" disabled={!canEditAll} {...register('plannedStart')} />
              </Field>
              <Field label="Срок" htmlFor="drawer-due">
                <input id="drawer-due" className="ks-input" type="date" disabled={!canEditAll} {...register('dueDate')} />
              </Field>
            </div>
          </div>
        </section>

        {submitError ? (
          <div className="ks-banner ks-banner--danger" role="alert">
            {submitError}
          </div>
        ) : null}

        {canEdit ? (
          <div className="ks-row" style={{ justifyContent: 'flex-end', gap: 8 }}>
            <Button type="button" variant="outline" onClick={onClose}>
              Закрыть
            </Button>
            <Button type="submit" loading={isSubmitting} disabled={!isDirty}>
              Сохранить
            </Button>
          </div>
        ) : null}
      </form>

      {canEditAll && !task.archivedAt ? (
        <section className={styles.section}>
          <h3 className="ks-h3">Архив</h3>
          {archiveArmed ? (
            <div className="ks-banner ks-banner--warn" role="alert">
              <div className="ks-col" style={{ gap: 8 }}>
                <span>
                  Архивировать задачу? Она исчезнет с доски и перестанет участвовать в нагрузке, но останется в истории
                  KPI за прошедшие периоды.
                </span>
                <div className="ks-row">
                  <Button
                    variant="danger"
                    size="sm"
                    loading={archive.isPending}
                    onClick={() =>
                      archive.mutate(undefined, {
                        onSuccess: () => {
                          onToast('Задача в архиве', 'success')
                          onClose()
                        },
                        onError: (error) => {
                          setArchiveArmed(false)
                          onToast(errorText(error), 'error')
                        },
                      })
                    }
                  >
                    Да, в архив
                  </Button>
                  <Button variant="outline" size="sm" onClick={() => setArchiveArmed(false)}>
                    Отмена
                  </Button>
                </div>
              </div>
            </div>
          ) : (
            <div className="ks-row">
              <Button variant="outline" size="sm" onClick={() => setArchiveArmed(true)}>
                Архивировать задачу
              </Button>
            </div>
          )}
        </section>
      ) : null}

      <section className={styles.section}>
        <h3 className="ks-h3">История</h3>
        {history.length === 0 ? (
          <p className="ks-xs">Событий пока нет.</p>
        ) : (
          <ol className={styles.history}>
            {history.map((event) => (
              <li key={event.id}>
                <span className={styles.historyDot} aria-hidden />
                <div className="ks-col" style={{ gap: 1, flex: 1 }}>
                  <span style={{ fontSize: 12.5, fontWeight: 600 }}>
                    {TASK_EVENT_TYPES[event.type] ?? 'Изменение задачи'}
                  </span>
                  <span className="ks-xs">
                    {event.fromValue || event.toValue
                      ? `${humanValue(event.fromValue)} → ${humanValue(event.toValue)} · `
                      : ''}
                    {event.actorName ?? 'Система'}
                  </span>
                </div>
                <span className="ks-xs ks-nums">{formatDateRu(event.at, 'd MMM, HH:mm')}</span>
              </li>
            ))}
          </ol>
        )}
      </section>
    </div>
  )
}

function toForm(task: TaskDto): EditForm {
  return {
    title: task.title,
    description: task.description ?? '',
    assigneeId: task.assigneeId ?? '',
    priority: task.priority,
    estimateHours: task.estimateHours === undefined || task.estimateHours === null ? '' : String(task.estimateHours),
    plannedStart: task.plannedStart ?? '',
    dueDate: task.dueDate ?? '',
  }
}

function humanValue(value?: string): string {
  if (!value) return '—'
  const known = Object.prototype.hasOwnProperty.call(TASK_STATUSES, value)
  return known ? meta(TASK_STATUSES, value).label : value
}
