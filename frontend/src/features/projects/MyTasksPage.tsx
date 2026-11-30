import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useChangeTaskStatus, useMyTasks } from '@/api/hooks'
import type { TaskStatus } from '@/api/types'
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  PageHeader,
  Segmented,
  Skeleton,
  useToast,
} from '@/design/ui'
import { PRIORITIES, TASK_STATUSES, meta, plural } from '@/shared/enums'
import { formatDateRu } from '@/shared/dates'
import { CONFLICT_MESSAGE, errorText, isConflict } from '@/shared/errors'
import { intParam, useUrlState } from '@/shared/url'
import styles from './MyTasksPage.module.css'

const STATUS_FILTERS = ['all', 'TODO', 'IN_PROGRESS', 'REVIEW', 'DONE'] as const
const STATUS_LIST: TaskStatus[] = ['TODO', 'IN_PROGRESS', 'REVIEW', 'DONE']

/** UX-ST-2: мои задачи + быстрая смена статуса (сценарий S6). */
export function MyTasksPage() {
  const { params, update } = useUrlState()
  const toast = useToast()
  const status = (STATUS_FILTERS.find((value) => value === params.get('status')) ?? 'all') as (typeof STATUS_FILTERS)[number]
  const overdue = params.get('overdue') === '1'
  const query = params.get('q') ?? ''
  const page = intParam(params, 'page', 0)
  const size = 25

  const tasks = useMyTasks({
    status: status === 'all' ? undefined : status,
    overdue: overdue ? true : undefined,
    query: query.trim() || undefined,
    page,
    size,
  })
  const changeStatus = useChangeTaskStatus()
  const [pendingId, setPendingId] = useState<string | null>(null)

  const total = tasks.data?.total ?? 0
  const pageCount = Math.max(1, Math.ceil(total / size))
  const items = tasks.data?.items ?? []

  const moveTo = (taskId: string, next: TaskStatus, version: number) => {
    setPendingId(taskId)
    changeStatus.mutate(
      { taskId, status: next, version },
      {
        onSuccess: () => toast.push('Статус обновлён', 'success'),
        onError: (error) => toast.push(isConflict(error) ? CONFLICT_MESSAGE : errorText(error), 'error'),
        onSettled: () => setPendingId(null),
      },
    )
  }

  return (
    <div className={styles.page}>
      <PageHeader
        title="Мои задачи"
        subtitle="Задачи из проектов, где вы исполнитель. Статус меняется прямо в списке — история сохраняется."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Мои задачи' }]}
        badge={
          <Badge tone="outline">
            {total} {plural(total, 'задача', 'задачи', 'задач')}
          </Badge>
        }
      />

      <div className={styles.toolbar}>
        <Segmented
          label="Статус задач"
          items={STATUS_FILTERS.map((value) => ({
            id: value,
            label: value === 'all' ? 'Все' : meta(TASK_STATUSES, value).label,
          }))}
          value={status}
          onChange={(value) => update({ status: value === 'all' ? null : value, page: null })}
        />
        <input
          className="ks-input"
          style={{ maxWidth: 240, minHeight: 34 }}
          type="search"
          value={query}
          placeholder="Поиск по названию"
          aria-label="Поиск по моим задачам"
          onChange={(event) => update({ q: event.target.value || null }, { resetPage: true })}
        />
        <label className="ks-row" style={{ gap: 6, fontSize: 12.5 }}>
          <input
            type="checkbox"
            checked={overdue}
            onChange={(event) => update({ overdue: event.target.checked ? '1' : null }, { resetPage: true })}
          />
          Только просроченные
        </label>
      </div>

      {tasks.isLoading ? (
        <Card>
          <div className="ks-col" style={{ gap: 8 }} aria-busy>
            {[0, 1, 2, 3, 4].map((index) => (
              <Skeleton key={index} height={34} />
            ))}
          </div>
        </Card>
      ) : tasks.isError ? (
        <ErrorState title="Не удалось загрузить задачи" message={errorText(tasks.error)} onRetry={() => void tasks.refetch()} />
      ) : items.length === 0 ? (
        <EmptyState
          icon="☑"
          title={status === 'DONE' ? 'Выполненных задач нет' : 'Задач нет'}
          description={
            status === 'DONE'
              ? 'Как только вы закроете задачу, она появится здесь.'
              : 'Новые задачи появятся, когда руководитель проекта назначит вас исполнителем.'
          }
          action={
            <Link to="/projects">
              <Button variant="outline" size="sm">
                Посмотреть проекты
              </Button>
            </Link>
          }
        />
      ) : (
        <Card tight>
          <div className="ks-table-wrap">
            <table className="ks-table ks-table--compact" aria-label="Мои задачи">
              <thead>
                <tr>
                  <th scope="col">Задача</th>
                  <th scope="col">Проект</th>
                  <th scope="col">Статус</th>
                  <th scope="col">Приоритет</th>
                  <th scope="col">Срок</th>
                  <th scope="col" className="ks-table__num">
                    Оценка
                  </th>
                </tr>
              </thead>
              <tbody>
                {items.map((task) => (
                  <tr key={task.id}>
                    <td>
                      <Link to={`/projects/${task.projectId}/tasks/${task.id}`}>{task.title}</Link>
                    </td>
                    <td>{task.projectName ?? '—'}</td>
                    <td>
                      <select
                        className="ks-select"
                        style={{ width: 148, minHeight: 30, padding: '2px 8px', fontSize: 12.5 }}
                        value={task.status}
                        aria-label={`Статус задачи «${task.title}»`}
                        disabled={pendingId === task.id}
                        onChange={(event) => moveTo(task.id, event.target.value as TaskStatus, task.version)}
                      >
                        {STATUS_LIST.map((code) => (
                          <option key={code} value={code}>
                            {meta(TASK_STATUSES, code).label}
                          </option>
                        ))}
                      </select>
                    </td>
                    <td>
                      <Badge tone={meta(PRIORITIES, task.priority).tone}>{meta(PRIORITIES, task.priority).label}</Badge>
                    </td>
                    <td className="ks-nums">
                      <span className={task.overdue ? styles.overdue : undefined}>
                        {formatDateRu(task.dueDate, 'd MMM yyyy')}
                      </span>
                      {task.overdue ? (
                        <Badge tone="danger" title="Срок истёк">
                          просрочено
                        </Badge>
                      ) : null}
                    </td>
                    <td className="ks-table__num ks-nums">{task.estimateHours ? `${task.estimateHours} ч` : '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Card>
      )}

      {!tasks.isLoading && !tasks.isError && items.length > 0 ? (
        <div className={styles.pagination}>
          <span className="ks-xs">
            Показано {page * size + 1}–{Math.min((page + 1) * size, total)} из {total}
          </span>
          <div className="ks-row" style={{ gap: 8 }}>
            <Button variant="outline" size="sm" disabled={page === 0} onClick={() => update({ page: page - 1 || null })}>
              Назад
            </Button>
            <span className="ks-xs ks-nums">
              {page + 1} / {pageCount}
            </span>
            <Button
              variant="outline"
              size="sm"
              disabled={page + 1 >= pageCount}
              onClick={() => update({ page: page + 1 })}
            >
              Вперёд
            </Button>
          </div>
        </div>
      ) : null}
    </div>
  )
}
