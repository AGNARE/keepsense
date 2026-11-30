import { Link } from 'react-router-dom'
import { useAuth } from '@/app/auth'
import { useQueue } from '@/api/hooks'
import { Badge, Button, Card, EmptyState, PageHeader, Skeleton, Stat } from '@/design/ui'
import type { QueueBlock, QueueItem } from '@/api/types'
import { ROLES, meta, plural } from '@/shared/enums'
import styles from './QueuePage.module.css'

/** «Моя очередь» — единственный источник «что делать сейчас» (UX-2, UX-HR-1/MG-1/OW-1/ST-1). */
export function QueuePage() {
  const { me } = useAuth()
  const queue = useQueue()
  const role = me?.user.role ?? 'EMPLOYEE'
  const blocks = queue.data?.blocks ?? fallbackBlocks(role, me?.queueCounts ?? {})
  const kpis = queue.data?.kpis ?? []

  return (
    <div className="ks-col" style={{ gap: 18 }}>
      <PageHeader
        title="Моя очередь"
        subtitle={greeting(role, me?.user.fullName)}
        badge={<Badge tone="outline">{meta(ROLES, role).label}</Badge>}
        actions={
          <Button variant="outline" size="sm" onClick={() => window.location.reload()}>
            Обновить
          </Button>
        }
      />

      {queue.isError ? (
        <div className="ks-banner ks-banner--warn">
          Очередь недоступна: {queue.error instanceof Error ? queue.error.message : 'сервис отвечает ошибкой'}. Ниже —
          разделы, доступные вашей роли.
        </div>
      ) : null}

      {kpis.length ? (
        <div className={styles.kpiRow}>
          {kpis.map((kpi) => (
            <Stat
              key={kpi.label}
              label={kpi.label}
              value={kpi.value}
              hint={kpi.hint}
              tone={(kpi.tone as never) ?? 'neutral'}
            />
          ))}
        </div>
      ) : null}

      {queue.isLoading ? (
        <div className="ks-col" style={{ gap: 14 }}>
          <Skeleton height={140} />
          <Skeleton height={140} />
        </div>
      ) : (
        <div className={styles.grid}>
          {blocks.map((block) => (
            <BlockCard key={block.id} block={block} />
          ))}
        </div>
      )}

      <Card title="Как устроен цикл">
        <div className={styles.loop}>
          {['Данные', 'Сигналы', 'Оценка риска', 'Рекомендация', 'Предложение', 'Согласование', 'Исполнение', 'Результат'].map(
            (step, index) => (
              <div key={step} className={styles.loopStep}>
                <span className={styles.loopIndex}>{index + 1}</span>
                {step}
              </div>
            ),
          )}
        </div>
        <p className="ks-xs" style={{ marginTop: 10 }}>
          Каждый шаг наблюдаем: действия имеют статус, ответственного, срок и итог, а риск пересчитывается автоматически.
        </p>
      </Card>
    </div>
  )
}

function BlockCard({ block }: { block: QueueBlock }) {
  return (
    <Card
      title={
        <span className="ks-row" style={{ gap: 8 }}>
          {block.title}
          <Badge tone={block.count ? 'brand' : 'neutral'}>{block.count}</Badge>
        </span>
      }
      actions={
        block.allTo ? (
          <Link to={block.allTo} className="ks-xs">
            Показать все
          </Link>
        ) : null
      }
      tight
    >
      {block.items.length === 0 ? (
        <EmptyState
          icon="✓"
          title="Всё разобрано"
          description={block.hint ?? 'Новых задач в этом блоке нет — можно заняться улучшением данных.'}
        />
      ) : (
        <ul className={styles.list}>
          {block.items.map((item, index) => (
            <li key={`${item.to}-${index}`}>
              <QueueRow item={item} />
            </li>
          ))}
        </ul>
      )}
    </Card>
  )
}

function QueueRow({ item }: { item: QueueItem }) {
  return (
    <Link to={item.to} className={styles.row}>
      <span className={styles.rowMain}>
        <span className={styles.rowTitle}>{item.title}</span>
        {item.subtitle ? <span className={styles.rowSub}>{item.subtitle}</span> : null}
      </span>
      {item.badge ? <Badge tone={item.badge.tone as never}>{item.badge.label}</Badge> : null}
      {item.meta ? <span className={styles.rowMeta}>{item.meta}</span> : null}
      <span className={styles.chevron} aria-hidden>
        ›
      </span>
    </Link>
  )
}

function greeting(role: string, name?: string): string {
  const first = name?.split(' ')[1] ?? name?.split(' ')[0] ?? ''
  const who = first ? `, ${first}` : ''
  switch (role) {
    case 'HR':
      return `Что требует решения сегодня${who}. Порядок блоков — приоритет работы.`
    case 'MANAGER':
      return `Ваша команда и ваши предложения${who}.`
    case 'OWNER':
      return `Картина компании, бюджет и решения, которые ждут вас${who}.`
    default:
      return `Ваши задачи, часы и опросы${who}.`
  }
}

/** Запасная очередь, если модуль аналитики ещё не отдал контракт /home/queue. */
function fallbackBlocks(role: string, counts: Record<string, number>): QueueBlock[] {
  const count = (key: string) => counts[key] ?? 0
  const common: QueueBlock[] = [
    {
      id: 'data',
      title: 'Данные',
      hint: 'Проверьте покрытие данных и последний импорт.',
      count: 0,
      items: [
        {
          kind: 'link',
          title: 'Проверить покрытие данных',
          subtitle: 'Без данных оценка риска показывается как «Нет оценки»',
          to: '/risk',
        },
      ],
    },
  ]
  switch (role) {
    case 'HR':
      return [
        {
          id: 'to-decide',
          title: 'Требуют решения',
          count: count('toDecide'),
          allTo: '/risk?level=HIGH',
          hint: 'Сотрудники с высоким уровнем внимания без активного действия.',
          items: [],
        },
        {
          id: 'to-approve',
          title: 'На согласование',
          count: count('toApprove'),
          allTo: '/actions?tab=proposed',
          hint: 'Предложения руководителей ждут вашего решения.',
          items: [],
        },
        {
          id: 'overdue',
          title: 'Просрочено',
          count: count('overdue'),
          allTo: '/actions?tab=overdue',
          hint: 'Утверждённые меры с истёкшим сроком.',
          items: [],
        },
        ...common,
      ]
    case 'MANAGER':
      return [
        { id: 'team', title: 'Команда: внимание', count: count('teamAttention'), allTo: '/people?scope=team', items: [] },
        { id: 'mine', title: 'Мои предложения', count: count('myProposals'), allTo: '/actions?mine=1', items: [] },
        { id: 'one-on-ones', title: '1:1 на этой неделе', count: count('oneOnOnes'), allTo: '/one-on-ones', items: [] },
        { id: 'rating', title: 'Нужна оценка за месяц', count: count('rating'), allTo: '/ratings', items: [] },
      ]
    case 'OWNER':
      return [
        { id: 'approve', title: 'На утверждение', count: count('toApprove'), allTo: '/actions?tab=proposed', items: [] },
        { id: 'budget', title: 'Бюджет мотивации', count: 0, allTo: '/system/budget', items: [] },
        { id: 'picture', title: 'Картина компании', count: 0, allTo: '/risk', items: [] },
        { id: 'outcomes', title: 'Результаты мер', count: 0, allTo: '/metrics/outcomes', items: [] },
      ]
    default:
      return [
        { id: 'tasks', title: 'Мои задачи', count: count('myTasks'), allTo: '/me/tasks', items: [] },
        { id: 'pulse', title: 'Пульс-опрос', count: count('pulse'), allTo: '/surveys', items: [] },
        { id: 'meetings', title: '1:1 на неделе', count: count('oneOnOnes'), allTo: '/one-on-ones', items: [] },
        { id: 'hours', title: 'Часы за сегодня', count: 0, allTo: '/time', items: [] },
      ]
  }
}

export function queueSummary(count: number): string {
  return `Элементов: ${count} ${plural(count, 'элемент', 'элемента', 'элементов')}`
}
