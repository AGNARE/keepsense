import { useMemo } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useTimeline } from '@/api/hooks'
import type { TimelineBarDto, TimelineGroupDto } from '@/api/types'
import { ApiError } from '@/api/client'
import { Badge, EmptyState, ErrorState, LinkButton, PageHeader, Skeleton } from '@/design/ui'
import { PRIORITIES, TASK_STATUSES, meta, plural } from '@/shared/enums'
import { addDaysIso, formatDateRu, formatRangeRu, todayIso } from '@/shared/dates'
import { errorText } from '@/shared/errors'
import styles from './TimelinePage.module.css'

/** UX-PR-3 / FR-PRJ-6: план-график по planned_start–due_date, группировка по исполнителю. */
export function TimelinePage() {
  const { id } = useParams<{ id: string }>()
  const timeline = useTimeline(id)

  const domain = useMemo(() => {
    const groups = timeline.data?.groups ?? []
    const starts = groups.flatMap((group) => group.tasks.map((task) => task.plannedStart)).filter(isDate)
    const ends = groups.flatMap((group) => group.tasks.map((task) => task.dueDate)).filter(isDate)
    const from = timeline.data?.from ?? timeline.data?.project.plannedStart ?? starts.sort()[0] ?? todayIso()
    const to = timeline.data?.to ?? timeline.data?.project.plannedEnd ?? ends.sort().at(-1) ?? addDaysIso(from, 21)
    return from <= to ? { from, to } : { from: to, to: from }
  }, [timeline.data])

  if (!id) return null

  if (timeline.isLoading) {
    return (
      <div className="ks-col" style={{ gap: 16 }} aria-busy>
        <Skeleton height={30} width={320} />
        <Skeleton height={320} />
      </div>
    )
  }

  if (timeline.isError) {
    const notFound = timeline.error instanceof ApiError && timeline.error.status === 404
    return (
      <div className="ks-col" style={{ gap: 16 }}>
        {notFound ? (
          <EmptyState
            icon="⌕"
            title="Проект не найден"
            description="План-график недоступен: проект не существует или ссылка устарела."
            action={<LinkButton to="/projects" variant="outline">К проектам</LinkButton>}
          />
        ) : (
          <ErrorState
            title="Не удалось построить план-график"
            message={errorText(timeline.error)}
            onRetry={() => void timeline.refetch()}
          />
        )}
      </div>
    )
  }

  const data = timeline.data
  if (!data) return null

  const totalDays = daysBetween(domain.from, domain.to) + 1
  const totalBars = data.groups.reduce((sum, group) => sum + group.tasks.length, 0)
  const months = monthSegments(domain.from, domain.to)
  const today = todayIso()
  const todayOffset = daysBetween(domain.from, today)

  return (
    <div className={styles.page}>
      <PageHeader
        title={`${data.project.name} — план-график`}
        subtitle={`Полосы задач по плановым датам. Режим только для чтения: изменения — на доске проекта. Период: ${formatRangeRu(domain.from, domain.to)}.`}
        crumbs={[
          { label: 'Главная', to: '/' },
          { label: 'Проекты', to: '/projects' },
          { label: data.project.name, to: `/projects/${data.project.id}` },
          { label: 'План-график' },
        ]}
        badge={
          <span className="ks-wrap">
            <Badge tone="outline">{totalBars} задач</Badge>
            {data.groups.some((group) => group.tasks.some((task) => task.overdue)) ? (
              <Badge tone="danger">есть просроченные</Badge>
            ) : null}
          </span>
        }
        actions={
          <LinkButton to={`/projects/${data.project.id}`} variant="outline" size="sm">
            К доске
          </LinkButton>
        }
      />

      {totalBars === 0 ? (
        <EmptyState
          icon="▭"
          title="Пока нечего планировать"
          description="На графике появятся задачи с плановой датой начала и сроком. Создайте задачи на доске проекта."
          action={<LinkButton to={`/projects/${data.project.id}`} variant="outline">Открыть доску</LinkButton>}
        />
      ) : (
        <div className={styles.wrap}>
          <div className={styles.scroll}>
            <div className={styles.inner} style={{ minWidth: `${Math.max(totalDays * 26, 720)}px` }}>
              <div className={styles.monthRow}>
                <div className={styles.labelCell} aria-hidden />
                <div className={styles.track}>
                  {months.map((month) => (
                    <div key={month.key} className={styles.month} style={{ width: `${(month.days / totalDays) * 100}%` }}>
                      <span>{month.label}</span>
                    </div>
                  ))}
                </div>
              </div>

              {data.groups.map((group) => (
                <TimelineGroup
                  key={group.assigneeId ?? 'none'}
                  group={group}
                  projectId={data.project.id}
                  from={domain.from}
                  totalDays={totalDays}
                  todayOffset={todayOffset}
                />
              ))}

              <div className={styles.legend}>
                <span className={styles.legendItem}>
                  <span className={styles.legendBar} /> В работе
                </span>
                <span className={styles.legendItem}>
                  <span className={`${styles.legendBar} ${styles.legendBarDone}`} /> Готово
                </span>
                <span className={styles.legendItem}>
                  <span className={`${styles.legendBar} ${styles.legendBarOverdue}`} /> Просрочено
                </span>
                <span className={styles.legendItem}>
                  <span className={styles.legendToday} /> Сегодня
                </span>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

function TimelineGroup({
  group,
  projectId,
  from,
  totalDays,
  todayOffset,
}: {
  group: TimelineGroupDto
  projectId: string
  from: string
  totalDays: number
  todayOffset: number
}) {
  return (
    <div className={styles.group}>
      <div className={styles.groupHead}>
        <span className={styles.assignee}>{group.assigneeName ?? 'Без исполнителя'}</span>
        <span className="ks-xs">
          {group.tasks.length} {plural(group.tasks.length, 'задача', 'задачи', 'задач')}
        </span>
      </div>
      {group.tasks.map((task) => (
        <TimelineRow
          key={task.id}
          task={task}
          projectId={projectId}
          from={from}
          totalDays={totalDays}
          todayOffset={todayOffset}
        />
      ))}
    </div>
  )
}

function TimelineRow({
  task,
  projectId,
  from,
  totalDays,
  todayOffset,
}: {
  task: TimelineBarDto
  projectId: string
  from: string
  totalDays: number
  todayOffset: number
}) {
  const start = task.plannedStart ?? task.dueDate ?? from
  const end = task.dueDate ?? task.plannedStart ?? start
  const left = clamp(daysBetween(from, start), 0, totalDays - 1)
  const span = Math.max(1, daysBetween(start, end) + 1)
  const width = Math.min(totalDays - left, span)
  const tone = task.overdue ? 'overdue' : task.status === 'DONE' ? 'done' : 'active'

  return (
    <div className={styles.row}>
      <div className={styles.labelCell}>
        <span className={styles.taskLink} title={task.title}>
          {task.title}
        </span>
      </div>
      <div className={styles.track}>
        {todayOffset >= 0 && todayOffset < totalDays ? (
          <span
            className={styles.todayLine}
            style={{ left: `${((todayOffset + 0.5) / totalDays) * 100}%` }}
            aria-hidden
          />
        ) : null}
        <Link
          to={`/projects/${projectId}/tasks/${task.id}`}
          className={`${styles.bar} ${styles[`bar_${tone}`]}`}
          style={{ left: `${(left / totalDays) * 100}%`, width: `${(width / totalDays) * 100}%` }}
          title={`${task.title} · ${formatDateRu(start, 'd MMM')} — ${formatDateRu(end, 'd MMM yyyy')} · ${meta(TASK_STATUSES, task.status).label} · ${meta(PRIORITIES, task.priority).label}`}
        >
          <span className={styles.barLabel}>{task.title}</span>
        </Link>
      </div>
    </div>
  )
}

function isDate(value: string | undefined): value is string {
  return typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value)
}

function daysBetween(from: string, to: string): number {
  const start = new Date(`${from}T00:00:00`).getTime()
  const end = new Date(`${to}T00:00:00`).getTime()
  if (Number.isNaN(start) || Number.isNaN(end)) return 0
  return Math.round((end - start) / 86_400_000)
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(Math.max(value, min), max)
}

const MONTH_NAMES = [
  'янв',
  'фев',
  'мар',
  'апр',
  'май',
  'июн',
  'июл',
  'авг',
  'сен',
  'окт',
  'ноя',
  'дек',
]

function monthSegments(from: string, to: string): { key: string; label: string; days: number }[] {
  const segments: { key: string; label: string; days: number }[] = []
  const start = new Date(`${from}T00:00:00`)
  const end = new Date(`${to}T00:00:00`)
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) return segments
  const cursor = new Date(start.getFullYear(), start.getMonth(), 1)
  while (cursor <= end) {
    const monthStart = new Date(Math.max(cursor.getTime(), start.getTime()))
    const monthEnd = new Date(
      Math.min(new Date(cursor.getFullYear(), cursor.getMonth() + 1, 0).getTime(), end.getTime()),
    )
    const days = Math.round((monthEnd.getTime() - monthStart.getTime()) / 86_400_000) + 1
    segments.push({
      key: `${cursor.getFullYear()}-${cursor.getMonth()}`,
      label: `${MONTH_NAMES[cursor.getMonth()]} ${String(cursor.getFullYear()).slice(2)}`,
      days,
    })
    cursor.setMonth(cursor.getMonth() + 1)
  }
  return segments
}
