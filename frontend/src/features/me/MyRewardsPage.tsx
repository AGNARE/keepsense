import { useMemo } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '@/app/auth'
import { useActions } from '@/api/hooks'
import type { HrActionDto } from '@/api/types'
import {
  Badge,
  Card,
  EmptyState,
  EnumBadge,
  ErrorState,
  PageHeader,
  TableSkeleton,
} from '@/design/ui'
import { ACTION_STATUSES, REWARD_LEVELS, formatDate, labelOf, money, plural } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import styles from './MePages.module.css'

/**
 * UX-ST-6 / FR-ACT-11: «Мои поощрения» — только свои премии в статусах `APPROVED`/`DONE`,
 * без основания, риска и служебных полей.
 */
export function MyRewardsPage() {
  const { me } = useAuth()
  const actions = useActions({ type: 'BONUS', size: 100 })

  const rows = useMemo(() => {
    const employeeId = me?.user.employeeId
    return (actions.data?.items ?? []).filter(
      (action) =>
        action.type === 'BONUS' &&
        (action.status === 'APPROVED' || action.status === 'DONE') &&
        (!employeeId || action.employeeId === employeeId),
    )
  }, [actions.data, me?.user.employeeId])

  const currency = me?.organization.currency ?? 'KGS'
  const total = rows.reduce((sum, action) => sum + (action.amount ? Number(action.amount) : 0), 0)
  const approved = rows.filter((action) => action.status === 'APPROVED').length
  const paid = rows.filter((action) => action.status === 'DONE').length

  return (
    <div className={styles.page}>
      <PageHeader
        title="Мои поощрения"
        subtitle="Утверждённые и выплаченные премии по вам. Суммы — только ваши; основание, риск и служебные поля здесь не показываются."
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Мои поощрения' }]}
        badge={
          <Badge tone="outline">
            {rows.length ? `${rows.length} ${plural(rows.length, 'поощрение', 'поощрения', 'поощрений')}` : 'Пока нет'}
          </Badge>
        }
      />

      <div className="ks-row" style={{ gap: 12, flexWrap: 'wrap' }}>
        <Badge tone="ok">Утверждено: {approved}</Badge>
        <Badge tone="outline">Выплачено: {paid}</Badge>
        {rows.length > 0 ? (
          <span className="ks-sm">
            Всего: <span className={styles.money}>{money(total, currency)}</span>
          </span>
        ) : null}
      </div>

      <Card tight>
        {actions.isLoading ? (
          <TableSkeleton rows={4} />
        ) : actions.isError ? (
          <ErrorState
            title="Не удалось загрузить поощрения"
            message={errorText(actions.error)}
            onRetry={() => void actions.refetch()}
          />
        ) : rows.length === 0 ? (
          <EmptyState
            icon="★"
            title="Поощрений пока нет"
            description="Когда руководитель предложит премию и её утвердят, она появится здесь. Черновики и отклонённые предложения сотруднику не показываются."
            action={
              <Link to="/me/data" className="ks-btn ks-btn--outline ks-btn--sm">
                Что обо мне известно
              </Link>
            }
          />
        ) : (
          <div className="ks-table-wrap">
            <table className="ks-table" aria-label="Мои поощрения">
              <caption className="ks-visually-hidden">
                Поощрения: {rows.length} {plural(rows.length, 'запись', 'записи', 'записей')}
              </caption>
              <thead>
                <tr>
                  <th scope="col">Поощрение</th>
                  <th scope="col">Уровень</th>
                  <th scope="col" className="ks-table__num">
                    Сумма
                  </th>
                  <th scope="col">Статус</th>
                  <th scope="col">Дата</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((action) => (
                  <RewardRow key={action.id} action={action} currency={currency} />
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <p className="ks-xs" style={{ margin: 0 }}>
        Сумма рассчитывается сервером по уровню поощрения и окладу. Если выплата ещё не подтверждена HR, статус —
        «Утверждено». Вопросы по начислению — к HR.
      </p>
    </div>
  )
}

function RewardRow({ action, currency }: { action: HrActionDto; currency: string }) {
  return (
    <tr>
      <td>
        <div className={styles.rewardTitle}>
          <span>{action.title}</span>
          <span className={styles.rewardMeta}>{action.measureTypeTitle ?? 'Премия'}</span>
        </div>
      </td>
      <td>{action.rewardLevel ? labelOf(REWARD_LEVELS, action.rewardLevel) : '—'}</td>
      <td className={`ks-table__num ${styles.money}`}>{action.amount ? money(action.amount, action.currency ?? currency) : '—'}</td>
      <td>
        <EnumBadge dictionary={ACTION_STATUSES} code={action.status} />
      </td>
      <td className="ks-nums">
        {formatDate(action.doneAt ?? action.decidedAt ?? action.createdAt)}
      </td>
    </tr>
  )
}
