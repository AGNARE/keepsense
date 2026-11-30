import { useMemo, useState } from 'react'
import { Link, Outlet, useParams } from 'react-router-dom'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import {
  DndContext,
  DragOverlay,
  KeyboardSensor,
  PointerSensor,
  useDraggable,
  useDroppable,
  useSensor,
  useSensors,
  type DragEndEvent,
  type DragStartEvent,
} from '@dnd-kit/core'
import { CSS } from '@dnd-kit/utilities'
import { sortableKeyboardCoordinates } from '@dnd-kit/sortable'
import { ApiError } from '@/api/client'
import { useAuth } from '@/app/auth'
import { useBoard, useCreateTask, useMoveTask } from '@/api/hooks'
import type { BoardColumnDto, TaskDto, TaskPriority, TaskStatus } from '@/api/types'
import {
  Badge,
  Button,
  EmptyState,
  ErrorState,
  Field,
  LinkButton,
  Modal,
  PageHeader,
  Skeleton,
  useToast,
} from '@/design/ui'
import { PRIORITIES, TASK_STATUSES, meta, plural } from '@/shared/enums'
import { formatDateRu, todayIso } from '@/shared/dates'
import { CONFLICT_MESSAGE, errorText, isConflict } from '@/shared/errors'
import { enumParam, useUrlState } from '@/shared/url'
import styles from './BoardPage.module.css'

const STATUS_ORDER: TaskStatus[] = ['TODO', 'IN_PROGRESS', 'REVIEW', 'DONE']
const PRIORITY_LIST = ['LOW', 'NORMAL', 'HIGH', 'CRITICAL'] as const

const taskSchema = z.object({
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

type TaskForm = z.infer<typeof taskSchema>

/** UX-PR-2: канбан-доска с перетаскиванием, счётчиками и фильтрами в URL (FR-PRJ-5, FR-PRJ-9). */
export function BoardPage() {
  const { id } = useParams<{ id: string }>()
  const { has, scopeOf, me } = useAuth()
  const { params, update } = useUrlState()
  const toast = useToast()

  const assignee = params.get('assignee') ?? ''
  const priority = enumParam(params, 'priority', PRIORITY_LIST)
  const query = params.get('q') ?? ''

  const board = useBoard(id, {
    assigneeId: assignee || undefined,
    priority: priority || undefined,
    query: query.trim() || undefined,
  })
  const move = useMoveTask(id ?? '')
  const [activeTask, setActiveTask] = useState<TaskDto | null>(null)
  const [createOpen, setCreateOpen] = useState(false)

  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 6 } }),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }),
  )

  const columns = useMemo<BoardColumnDto[]>(() => {
    const source = board.data?.columns ?? []
    return STATUS_ORDER.map(
      (status) => source.find((column) => column.status === status) ?? { status, count: 0, tasks: [] },
    )
  }, [board.data])

  const members = board.data?.project.members ?? []
  const canManageTasks = has('task.write') && scopeOf('task.write') !== 'SELF'
  const selfEmployeeId = me?.user.employeeId

  const handleDragStart = (event: DragStartEvent) => {
    const task = (board.data?.columns ?? [])
      .flatMap((column) => column.tasks)
      .find((item) => item.id === event.active.id)
    setActiveTask(task ?? null)
  }

  const handleDragEnd = (event: DragEndEvent) => {
    setActiveTask(null)
    const task = (board.data?.columns ?? []).flatMap((column) => column.tasks).find((item) => item.id === event.active.id)
    const status = event.over?.id as TaskStatus | undefined
    if (!task || !status || !STATUS_ORDER.includes(status) || task.status === status) return
    move.mutate(
      { taskId: task.id, status, version: task.version },
      {
        onError: (error) => {
          toast.push(isConflict(error) ? CONFLICT_MESSAGE : errorText(error), 'error')
        },
        onSuccess: () => toast.push(`Задача «${task.title}» — ${meta(TASK_STATUSES, status).label.toLowerCase()}`, 'success'),
      },
    )
  }

  if (!id) return null

  if (board.isLoading) {
    return (
      <div className="ks-col" style={{ gap: 16 }} aria-busy>
        <Skeleton height={30} width={360} />
        <div className={styles.columns}>
          {STATUS_ORDER.map((status) => (
            <Skeleton key={status} height={320} />
          ))}
        </div>
      </div>
    )
  }

  if (board.isError) {
    const notFound = board.error instanceof ApiError && board.error.status === 404
    const forbidden = board.error instanceof ApiError && board.error.status === 403
    return notFound || forbidden ? (
      <EmptyState
        icon={notFound ? '⌕' : '⛔'}
        title={notFound ? 'Проект не найден' : 'Проект вне вашего доступа'}
        description={
          notFound
            ? 'Возможно, ссылка устарела или проект удалён. Вернитесь к портфелю проектов.'
            : 'Доступ к проекту определяется участием. Попросите владельца проекта добавить вас в участники.'
        }
        action={
          <LinkButton to="/projects" variant="outline">
            К проектам
          </LinkButton>
        }
      />
    ) : (
      <ErrorState
        title="Не удалось открыть доску"
        message={errorText(board.error)}
        onRetry={() => void board.refetch()}
      />
    )
  }

  const project = board.data?.project
  if (!project) return null

  return (
    <div className={styles.page}>
      <PageHeader
        title={project.name}
        subtitle={
          <>
            {project.description?.trim() || 'Описание не заполнено.'}{' '}
            <span className="ks-xs">
              {project.plannedStart || project.plannedEnd
                ? `План: ${formatDateRu(project.plannedStart, 'd MMM')} — ${formatDateRu(project.plannedEnd, 'd MMM yyyy')}`
                : 'Плановые даты не заданы'}
            </span>
          </>
        }
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Проекты', to: '/projects' }, { label: project.name }]}
        badge={
          <span className="ks-wrap">
            <Badge tone={project.status === 'ARCHIVED' ? 'neutral' : 'ok'}>
              {project.status === 'ARCHIVED' ? 'Архив' : 'Активен'}
            </Badge>
            <Badge tone="outline">
              {(project.members?.length ?? 0)} {plural(project.members?.length ?? 0, 'участник', 'участника', 'участников')}
            </Badge>
          </span>
        }
        actions={
          <>
            <LinkButton to={`/projects/${project.id}/timeline`} variant="outline" size="sm">
              План-график
            </LinkButton>
            {canManageTasks ? (
              <Button size="sm" onClick={() => setCreateOpen(true)}>
                Новая задача
              </Button>
            ) : null}
          </>
        }
      />

      <div className={styles.filters}>
        <input
          className="ks-input"
          style={{ maxWidth: 260, minHeight: 34 }}
          type="search"
          value={query}
          placeholder="Поиск по названию"
          aria-label="Поиск задачи на доске"
          onChange={(event) => update({ q: event.target.value || null })}
        />
        <select
          className="ks-select"
          style={{ width: 'auto', minHeight: 34 }}
          value={assignee}
          aria-label="Фильтр по исполнителю"
          onChange={(event) => update({ assignee: event.target.value || null })}
        >
          <option value="">Все исполнители</option>
          {members.map((member) => (
            <option key={member.employeeId} value={member.employeeId}>
              {member.fullName}
            </option>
          ))}
        </select>
        <select
          className="ks-select"
          style={{ width: 'auto', minHeight: 34 }}
          value={priority}
          aria-label="Фильтр по приоритету"
          onChange={(event) => update({ priority: event.target.value || null })}
        >
          <option value="">Все приоритеты</option>
          {PRIORITY_LIST.map((code) => (
            <option key={code} value={code}>
              {meta(PRIORITIES, code).label}
            </option>
          ))}
        </select>
        {assignee || priority || query ? (
          <Button variant="ghost" size="sm" onClick={() => update({ assignee: null, priority: null, q: null })}>
            Сбросить фильтры
          </Button>
        ) : null}
        <span className="ks-grow" />
        <span className="ks-xs">
          {board.data?.total ?? 0} {plural(board.data?.total ?? 0, 'задача', 'задачи', 'задач')} с учётом фильтров
        </span>
      </div>

      <DndContext sensors={sensors} onDragStart={handleDragStart} onDragEnd={handleDragEnd} onDragCancel={() => setActiveTask(null)}>
        <div className={styles.columns}>
          {columns.map((column) => (
            <Column
              key={column.status}
              column={column}
              projectId={project.id}
              canDragAll={canManageTasks}
              selfEmployeeId={selfEmployeeId}
            />
          ))}
        </div>
        <DragOverlay dropAnimation={null}>
          {activeTask ? <TaskCardBody task={activeTask} /> : null}
        </DragOverlay>
      </DndContext>

      {createOpen ? (
        <NewTaskDialog
          projectId={project.id}
          members={members}
          onClose={() => setCreateOpen(false)}
        />
      ) : null}

      <Outlet />
    </div>
  )
}

function Column({
  column,
  projectId,
  canDragAll,
  selfEmployeeId,
}: {
  column: BoardColumnDto
  projectId: string
  canDragAll: boolean
  selfEmployeeId?: string
}) {
  const { setNodeRef, isOver } = useDroppable({ id: column.status })
  const statusMeta = meta(TASK_STATUSES, column.status)

  return (
    <section
      ref={setNodeRef}
      className={`${styles.column}${isOver ? ` ${styles.columnOver}` : ''}`}
      aria-label={`Колонка «${statusMeta.label}», задач: ${column.count}`}
    >
      <header className={styles.columnHead}>
        <span className="ks-row" style={{ gap: 7 }}>
          <span className={styles.statusDot} style={{ background: dotColor(column.status) }} aria-hidden />
          <span className="ks-h3">{statusMeta.label}</span>
        </span>
        <span className={styles.count}>{column.count}</span>
      </header>

      <div className={styles.cards}>
        {column.tasks.length === 0 ? (
          <div className={styles.columnEmpty}>Перетащите задачу сюда</div>
        ) : (
          column.tasks.map((task) => (
            <DraggableTask
              key={task.id}
              task={task}
              projectId={projectId}
              canDrag={canDragAll || (Boolean(selfEmployeeId) && task.assigneeId === selfEmployeeId)}
            />
          ))
        )}
      </div>
    </section>
  )
}

function DraggableTask({
  task,
  projectId,
  canDrag,
}: {
  task: TaskDto
  projectId: string
  canDrag: boolean
}) {
  const { attributes, listeners, setNodeRef, transform, isDragging } = useDraggable({
    id: task.id,
    data: { task },
    disabled: !canDrag,
  })

  return (
    <div
      ref={setNodeRef}
      className={`${styles.card}${isDragging ? ` ${styles.cardDragging}` : ''}`}
      style={{ transform: CSS.Translate.toString(transform) }}
    >
      <div className={styles.cardTop}>
        <Link to={`/projects/${projectId}/tasks/${task.id}`} className={styles.cardTitle}>
          {task.title}
        </Link>
        {canDrag ? (
          <button
            type="button"
            className={styles.handle}
            aria-label={`Перетащить задачу «${task.title}»`}
            {...attributes}
            {...listeners}
          >
            ⠿
          </button>
        ) : null}
      </div>
      <TaskCardBody task={task} compact />
    </div>
  )
}

function TaskCardBody({ task, compact }: { task: TaskDto; compact?: boolean }) {
  return (
    <>
      {!compact ? <span className={styles.cardTitle}>{task.title}</span> : null}
      <div className={styles.cardMeta}>
        <Badge tone={meta(PRIORITIES, task.priority).tone}>{meta(PRIORITIES, task.priority).label}</Badge>
        {task.dueDate ? (
          <span className={task.overdue ? styles.overdue : 'ks-xs'}>
            {task.overdue ? 'просрочено · ' : ''}
            {formatDateRu(task.dueDate, 'd MMM')}
          </span>
        ) : (
          <span className="ks-xs">без срока</span>
        )}
        {task.estimateHours ? <span className="ks-xs ks-nums">{task.estimateHours} ч</span> : null}
      </div>
      <div className={styles.cardFoot}>
        <span className={styles.assignee} title={task.assigneeName ?? 'Без исполнителя'}>
          {initials(task.assigneeName)}
        </span>
        <span className="ks-xs">{task.assigneeName ?? 'Без исполнителя'}</span>
        {task.reopenCount ? <Badge tone="warn">переоткрыта</Badge> : null}
      </div>
    </>
  )
}

function NewTaskDialog({
  projectId,
  members,
  onClose,
}: {
  projectId: string
  members: { employeeId: string; fullName: string }[]
  onClose: () => void
}) {
  const create = useCreateTask(projectId)
  const toast = useToast()
  const [submitError, setSubmitError] = useState<string | null>(null)

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<TaskForm>({
    resolver: zodResolver(taskSchema),
    defaultValues: {
      title: '',
      description: '',
      assigneeId: '',
      priority: 'NORMAL',
      estimateHours: '',
      plannedStart: todayIso(),
      dueDate: '',
    },
  })

  const submit = handleSubmit(async (values) => {
    setSubmitError(null)
    try {
      await create.mutateAsync({
        title: values.title.trim(),
        description: values.description.trim() || undefined,
        assigneeId: values.assigneeId || undefined,
        priority: values.priority as TaskPriority,
        estimateHours: values.estimateHours ? Number(values.estimateHours) : undefined,
        plannedStart: values.plannedStart || undefined,
        dueDate: values.dueDate || undefined,
      })
      toast.push('Задача создана', 'success')
      onClose()
    } catch (error) {
      setSubmitError(errorText(error))
    }
  })

  return (
    <Modal
      open
      onClose={onClose}
      title="Новая задача"
      description="Задача появится в колонке «К выполнению». Срок и оценка участвуют в расчёте нагрузки."
      footer={
        <>
          <Button type="button" variant="outline" onClick={onClose}>
            Отмена
          </Button>
          <Button type="submit" form="create-task-form" loading={isSubmitting}>
            Создать задачу
          </Button>
        </>
      }
    >
      <form id="create-task-form" onSubmit={submit} noValidate className="ks-col" style={{ gap: 14 }}>
        <Field label="Название" required htmlFor="task-title" error={errors.title?.message}>
          <input id="task-title" className="ks-input" autoFocus {...register('title')} />
        </Field>
        <Field label="Описание" htmlFor="task-description" error={errors.description?.message}>
          <textarea id="task-description" className="ks-textarea" rows={3} {...register('description')} />
        </Field>
        <div className={styles.formRow}>
          <Field label="Исполнитель" htmlFor="task-assignee">
            <select id="task-assignee" className="ks-select" {...register('assigneeId')}>
              <option value="">Без исполнителя</option>
              {members.map((member) => (
                <option key={member.employeeId} value={member.employeeId}>
                  {member.fullName}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Приоритет" htmlFor="task-priority">
            <select id="task-priority" className="ks-select" {...register('priority')}>
              {PRIORITY_LIST.map((code) => (
                <option key={code} value={code}>
                  {meta(PRIORITIES, code).label}
                </option>
              ))}
            </select>
          </Field>
        </div>
        <div className={styles.formRow}>
          <Field label="Плановое начало" htmlFor="task-start">
            <input id="task-start" className="ks-input" type="date" {...register('plannedStart')} />
          </Field>
          <Field label="Срок" htmlFor="task-due">
            <input id="task-due" className="ks-input" type="date" {...register('dueDate')} />
          </Field>
          <Field label="Оценка, часы" htmlFor="task-estimate" error={errors.estimateHours?.message} hint="0,5–200">
            <input id="task-estimate" className="ks-input" inputMode="decimal" {...register('estimateHours')} />
          </Field>
        </div>
        {submitError ? (
          <div className="ks-banner ks-banner--danger" role="alert">
            {submitError}
          </div>
        ) : null}
      </form>
    </Modal>
  )
}

function dotColor(status: TaskStatus): string {
  if (status === 'DONE') return 'var(--ok)'
  if (status === 'IN_PROGRESS') return 'var(--brand)'
  if (status === 'REVIEW') return 'var(--warn)'
  return 'var(--ink-soft)'
}

function initials(name?: string): string {
  if (!name) return '—'
  return (
    name
      .split(' ')
      .filter(Boolean)
      .slice(0, 2)
      .map((part) => part[0]?.toUpperCase() ?? '')
      .join('') || '—'
  )
}
