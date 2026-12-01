import { useState } from 'react'
import type { ReactNode } from 'react'
import { Link, useParams } from 'react-router-dom'
import { ApiError } from '@/api/client'
import { useAuth } from '@/app/auth'
import { useAction, useActionTransition, useBudgets } from '@/api/hooks'
import type { ActionOutcome, HrActionDto } from '@/api/types'
import {
  Badge,
  Banner,
  Button,
  Card,
  EmptyState,
  EnumBadge,
  ErrorState,
  Field,
  LinkButton,
  Modal,
  PageHeader,
  Progress,
  Skeleton,
  useToast,
} from '@/design/ui'
import {
  ACTION_EVENTS,
  ACTION_STATUSES,
  ACTION_TYPES,
  ALGORITHMS,
  OUTCOMES,
  REWARD_LEVELS,
  RISK_LEVELS,
  SEGMENTS,
  formatDate,
  meta,
  money,
  number,
} from '@/shared/enums'
import { CONFLICT_MESSAGE, errorText } from '@/shared/errors'
import styles from './ActionDetailPage.module.css'

type DialogKind = 'approve' | 'over' | 'reject' | 'cancel' | 'done'

const DIALOG_TITLES: Record<DialogKind, string> = {
  approve: 'Утвердить действие?',
  over: 'Утвердить сверх бюджета',
  reject: 'Отклонить действие',
  cancel: 'Отменить действие',
  done: 'Отметить выполненным',
}

/** UX-HR-5 / FR-ACT-10…12: карточка действия с основанием, историей и переходами по правам. */
export function ActionDetailPage() {
  const { id } = useParams<{ id: string }>()
  const { has, me } = useAuth()
  const toast = useToast()
  const actionQuery = useAction(id)
  const budgets = useBudgets(has('budget.read'))
  const transition = useActionTransition(id ?? '')

  const [dialog, setDialog] = useState<DialogKind | null>(null)
  const [problem, setProblem] = useState<{ code: string; message: string } | null>(null)

  if (actionQuery.isLoading) {
    return (
      <div className="ks-col" style={{ gap: 16 }} aria-busy>
        <Skeleton height={28} width={340} />
        <Skeleton height={16} width={480} />
        <Skeleton height={260} />
      </div>
    )
  }

  if (actionQuery.isError) {
    const notFound = actionQuery.error instanceof ApiError && actionQuery.error.status === 404
    return (
      <div className="ks-col" style={{ gap: 16 }}>
        {notFound ? (
          <EmptyState
            icon="⌕"
            title="Действие не найдено"
            description="Возможно, ссылка устарела или действие удалено. Вернитесь к списку действий."
            action={<LinkButton to="/actions">К списку действий</LinkButton>}
          />
        ) : (
          <ErrorState
            title="Не удалось открыть действие"
            message={errorText(actionQuery.error)}
            onRetry={() => void actionQuery.refetch()}
          />
        )}
      </div>
    )
  }

  const action = actionQuery.data?.action
  const events = actionQuery.data?.events ?? []
  if (!action) return null

  const salaryVisible = has('salary.read')
  const canApprove = has('action.approve')
  const canExecute = has('action.execute')
  const isAuthor = Boolean(action.proposedBy && me?.user.id === action.proposedBy)
  const canCancel = isAuthor || canApprove
  const currency = action.currency ?? me?.organization.currency ?? 'KGS'

  const budget =
    budgets.data?.find((item) => item.id === action.budgetId) ??
    budgets.data?.find(
      (item) =>
        (!action.basis?.departmentId || item.departmentId === action.basis.departmentId) &&
        item.periodStart <= new Date().toISOString().slice(0, 10) &&
        item.periodEnd >= new Date().toISOString().slice(0, 10),
    )

  const run = (kind: DialogKind, body: Record<string, unknown>) => {
    setProblem(null)
    const transitionName = kind === 'over' ? 'approve' : kind
    transition.mutate(
      { transition: transitionName, body },
      {
        onSuccess: () => {
          setDialog(null)
          setProblem(null)
          toast.push(
            kind === 'done'
              ? 'Итог сохранён, действие закрыто'
              : kind === 'reject'
                ? 'Действие отклонено'
                : kind === 'cancel'
                  ? 'Действие отменено'
                  : 'Действие утверждено',
            'success',
          )
        },
        onError: (error) => {
          const code = error instanceof ApiError ? error.code : 'ERROR'
          if (code === 'BUDGET_EXCEEDED' || code === 'BUDGET_NOT_SET') {
            setProblem({ code, message: errorText(error) })
            // Владелец может утвердить сверх бюджета, но только с комментарием (FR-ACT-6).
            setDialog(code === 'BUDGET_EXCEEDED' && has('budget.manage') ? 'over' : null)
            return
          }
          if (code === 'SELF_ACTION_FORBIDDEN') {
            setProblem({
              code,
              message:
                'Своё предложение утверждать нельзя: решение принимает другой человек. Попросите HR или владельца рассмотреть действие.',
            })
            setDialog(null)
            return
          }
          if (code === 'INVALID_TRANSITION') {
            setProblem({ code, message: errorText(error) })
            setDialog(null)
            void actionQuery.refetch()
            return
          }
          if (code === 'CONFLICT_VERSION') {
            setProblem({ code, message: CONFLICT_MESSAGE })
            setDialog(null)
            void actionQuery.refetch()
            return
          }
          setProblem({ code, message: errorText(error) })
          setDialog(null)
        },
      },
    )
  }

  const transitions: { kind: DialogKind; label: string; variant: 'primary' | 'outline' | 'danger' }[] = []
  if (action.status === 'PROPOSED') {
    if (canApprove) {
      transitions.push({ kind: 'approve', label: 'Утвердить', variant: 'primary' })
      transitions.push({ kind: 'reject', label: 'Отклонить', variant: 'danger' })
    }
    if (canCancel) transitions.push({ kind: 'cancel', label: 'Отменить', variant: 'outline' })
  } else if (action.status === 'APPROVED') {
    if (canExecute) transitions.push({ kind: 'done', label: 'Выполнено', variant: 'primary' })
    if (canCancel) transitions.push({ kind: 'cancel', label: 'Отменить', variant: 'outline' })
  }

  return (
    <div className={styles.page}>
      <PageHeader
        title={action.title}
        subtitle={
          <span className="ks-row" style={{ gap: 8, flexWrap: 'wrap' }}>
            <Link to={`/people/${action.employeeId}?tab=actions`}>{action.employeeName ?? 'Сотрудник'}</Link>
            <span aria-hidden>·</span>
            <span>{meta(ACTION_TYPES, action.type).label}</span>
            {action.measureTypeTitle ? (
              <>
                <span aria-hidden>·</span>
                <span>{action.measureTypeTitle}</span>
              </>
            ) : null}
          </span>
        }
        crumbs={[
          { label: 'Главная', to: '/' },
          { label: 'Действия', to: '/actions' },
          { label: action.title },
        ]}
        badge={
          <span className="ks-wrap">
            <EnumBadge dictionary={ACTION_STATUSES} code={action.status} />
            {action.rewardLevel ? <Badge tone={meta(REWARD_LEVELS, action.rewardLevel).tone}>{meta(REWARD_LEVELS, action.rewardLevel).label}</Badge> : null}
            {action.overBudget ? <Badge tone="warn">сверх бюджета</Badge> : null}
            {action.selfApproved ? <Badge tone="outline">самоутверждение</Badge> : null}
          </span>
        }
        actions={
          <LinkButton to={`/people/${action.employeeId}?tab=signals`} variant="outline" size="sm">
            Карточка сотрудника
          </LinkButton>
        }
      />

      {problem ? (
        <Banner
          tone="danger"
          title={problem.code === 'BUDGET_EXCEEDED' ? 'Недостаточно бюджета' : 'Действие не выполнено'}
          action={
            problem.code === 'BUDGET_EXCEEDED' || problem.code === 'BUDGET_NOT_SET' ? (
              <LinkButton to="/system/budget" variant="outline" size="sm">
                Открыть бюджет
              </LinkButton>
            ) : null
          }
        >
          {problem.message}
          {problem.code === 'BUDGET_EXCEEDED' && has('budget.manage')
            ? ' Владелец может утвердить сверх бюджета с комментарием — действие получит метку «сверх бюджета».'
            : ''}
        </Banner>
      ) : null}

      <div className={styles.grid}>
        <div className={styles.main}>
          <Card title="Описание">
            <p className="ks-sm" style={{ whiteSpace: 'pre-line' }}>
              {action.description}
            </p>
            <div className={styles.metaGrid} style={{ marginTop: 12 }}>
              <Meta label="Ответственный" value={action.responsibleName ?? '—'} />
              <Meta label="Срок" value={action.dueDate ? formatDate(action.dueDate) : '—'} />
              <Meta label="Автор" value={action.proposedByName ?? '—'} />
              <Meta label="Создано" value={formatDate(action.createdAt, true)} />
            </div>
          </Card>

          {action.basis ? (
            <Card title="Основание" actions={<Badge tone="ai">снимок на момент создания</Badge>}>
              <dl className={styles.basis}>
                <BasisRow
                  label="Балл риска"
                  value={action.basis.riskScore === null || action.basis.riskScore === undefined ? '—' : `${number(action.basis.riskScore)} из 100`}
                />
                <BasisRow label="Уровень" value={<EnumBadge dictionary={RISK_LEVELS} code={action.basis.riskLevel} />} />
                <BasisRow
                  label="KPI"
                  value={action.basis.kpi === null || action.basis.kpi === undefined ? '—' : number(action.basis.kpi, 0)}
                />
                <BasisRow
                  label="Покрытие"
                  value={action.basis.coverage === null || action.basis.coverage === undefined ? '—' : `${action.basis.coverage} из 7`}
                />
                <BasisRow label="Алгоритм" value={<EnumBadge dictionary={ALGORITHMS} code={action.basis.algorithm} />} />
                <BasisRow label="Снимок на" value={action.basis.computedAt ? formatDate(action.basis.computedAt, true) : '—'} />
              </dl>
              <div className="ks-row" style={{ gap: 8, marginTop: 10, flexWrap: 'wrap' }}>
                <Link to={`/people/${action.employeeId}?tab=signals`} className="ks-xs">
                  Открыть сигналы сотрудника
                </Link>
                {action.basis.segment ? (
                  <span className="ks-row" style={{ gap: 6 }}>
                    <span className="ks-xs">Сегмент рекомендации:</span>
                    <EnumBadge dictionary={SEGMENTS} code={action.basis.segment} />
                  </span>
                ) : null}
              </div>
            </Card>
          ) : null}

          {action.status === 'DONE' || action.decisionComment || action.outcome ? (
            <Card title="Решение и итог">
              <div className={styles.metaGrid}>
                <Meta label="Решение" value={action.decidedByName ?? '—'} />
                <Meta label="Когда" value={action.decidedAt ? formatDate(action.decidedAt, true) : '—'} />
                <Meta label="Итог" value={<EnumBadge dictionary={OUTCOMES} code={action.outcome} />} />
                <Meta label="Закрыто" value={action.doneAt ? formatDate(action.doneAt, true) : '—'} />
              </div>
              {action.decisionComment ? (
                <blockquote className={styles.quote}>«{action.decisionComment}»</blockquote>
              ) : null}
              {action.outcomeComment ? <p className="ks-sm" style={{ marginTop: 8 }}>{action.outcomeComment}</p> : null}
            </Card>
          ) : null}

          <Card title="История" actions={<span className="ks-xs">{events.length}</span>}>
            {events.length === 0 ? (
              <p className="ks-xs">Событий пока нет — журнал заполнится при переходах статуса.</p>
            ) : (
              <ol className={styles.timeline}>
                {[...events].reverse().map((event, index) => (
                  <li key={event.id ?? `${event.type}-${event.at}-${index}`} className={styles.timelineItem}>
                    <span className={styles.dot} aria-hidden />
                    <div className="ks-col" style={{ gap: 2 }}>
                      <strong style={{ fontSize: 13 }}>
                        {event.typeTitle ?? ACTION_EVENTS[event.type] ?? 'Событие журнала'}
                      </strong>
                      <span className="ks-xs">
                        {event.actorName ?? 'Система'} · {formatDate(event.at, true)}
                      </span>
                      {event.fromStatus || event.toStatus ? (
                        <span className="ks-xs">
                          {event.fromStatus
                            ? `Статус: ${meta(ACTION_STATUSES, event.fromStatus).label} → ${
                                event.toStatus ? meta(ACTION_STATUSES, event.toStatus).label : '—'
                              }`
                            : `Статус: ${event.toStatus ? meta(ACTION_STATUSES, event.toStatus).label : '—'}`}
                        </span>
                      ) : null}
                      {eventComment(event.payload) ? (
                        <p className="ks-sm" style={{ marginTop: 2 }}>
                          «{eventComment(event.payload)}»
                        </p>
                      ) : null}
                    </div>
                  </li>
                ))}
              </ol>
            )}
          </Card>
        </div>

        <div className={styles.aside}>
          <Card title="Сумма и бюджет">
            {salaryVisible ? (
              <div className="ks-col" style={{ gap: 8 }}>
                <span className={styles.amount}>
                  {action.amount ? money(action.amount, currency) : action.type === 'BONUS' ? 'Сумма не рассчитана' : 'Без денежной суммы'}
                </span>
                {action.type === 'BONUS' && action.rewardLevel ? (
                  <span className="ks-xs">Уровень {meta(REWARD_LEVELS, action.rewardLevel).label} от оклада</span>
                ) : null}
                {budget ? (
                  <div className="ks-col" style={{ gap: 5 }}>
                    <span className="ks-xs">
                      Остаток бюджета: <strong>{money(budget.remaining, budget.currency)}</strong>
                    </span>
                    <Progress
                      value={Math.max(0, Number(budget.limit) - Number(budget.remaining))}
                      max={Number(budget.limit) || 1}
                      label="Использование бюджета"
                      tone={Number(budget.remaining) < 0 ? 'danger' : 'brand'}
                      height={6}
                    />
                    <span className="ks-xs">
                      {budget.departmentName ?? 'Вся организация'} · {formatDate(budget.periodStart)} —{' '}
                      {formatDate(budget.periodEnd)}
                    </span>
                  </div>
                ) : (
                  <span className="ks-xs">Бюджет на период не найден — премию утвердить не получится.</span>
                )}
                <Link to="/system/budget" className="ks-xs">
                  Бюджет мотивации
                </Link>
              </div>
            ) : (
              <p className="ks-xs">
                Сумму премии видят владелец и HR. Руководитель предлагает уровень поощрения, сумму рассчитывает сервер.
              </p>
            )}
          </Card>

          <Card title="Что можно сделать">
            {transitions.length === 0 ? (
              <p className="ks-xs">
                {action.status === 'DONE'
                  ? 'Действие закрыто: итог зафиксирован, изменить его нельзя.'
                  : action.status === 'REJECTED' || action.status === 'CANCELLED'
                    ? 'Действие закрыто без исполнения. При необходимости создайте новое предложение.'
                    : 'Для вашей роли переходы по этому действию недоступны.'}
              </p>
            ) : (
              <div className="ks-col" style={{ gap: 8 }}>
                {transitions.map((item) => (
                  <Button
                    key={item.kind}
                    variant={item.variant}
                    block
                    onClick={() => {
                      setProblem(null)
                      setDialog(item.kind)
                    }}
                  >
                    {item.label}
                  </Button>
                ))}
                <span className="ks-xs">
                  Все переходы записываются в журнал действия и аудит. Отклонение и отмена требуют комментария.
                </span>
              </div>
            )}
          </Card>
        </div>
      </div>

      <TransitionDialog
        kind={dialog}
        action={action}
        pending={transition.isPending}
        error={problem?.code === 'SELF_ACTION_FORBIDDEN' ? problem.message : null}
        onClose={() => setDialog(null)}
        onSubmit={(kind, body) => run(kind, body)}
      />
    </div>
  )
}

function TransitionDialog({
  kind,
  action,
  pending,
  error,
  onClose,
  onSubmit,
}: {
  kind: DialogKind | null
  action: HrActionDto
  pending: boolean
  error: string | null
  onClose: () => void
  onSubmit: (kind: DialogKind, body: Record<string, unknown>) => void
}) {
  const [comment, setComment] = useState('')
  const [outcome, setOutcome] = useState<ActionOutcome>('EFFECTIVE')
  const [touched, setTouched] = useState(false)

  const requiresComment = kind !== null && kind !== 'approve'
  const commentError = requiresComment && comment.trim().length === 0 ? 'Комментарий обязателен: он попадёт в журнал' : null

  const close = () => {
    setComment('')
    setTouched(false)
    onClose()
  }

  const submit = () => {
    if (!kind) return
    setTouched(true)
    if (commentError) return
    const body: Record<string, unknown> = {}
    if (comment.trim()) body.comment = comment.trim()
    if (kind === 'done') body.outcome = outcome
    onSubmit(kind, body)
  }

  return (
    <Modal
      open={kind !== null}
      onClose={close}
      title={kind ? DIALOG_TITLES[kind] : ''}
      description={
        kind === 'approve'
          ? `Действие по сотруднику «${action.employeeName ?? ''}» перейдёт в статус «Утверждено». Автор получит уведомление.`
          : kind === 'over'
            ? 'Бюджета не хватает. Утверждение сверх бюджета фиксируется в журнале и помечает действие как «сверх бюджета».'
            : kind === 'reject'
              ? 'Автор увидит комментарий и сможет предложить другое действие.'
              : kind === 'cancel'
                ? 'Действие закроется без исполнения. Комментарий увидит автор и HR.'
                : 'Итог и комментарий сохранятся в журнале и попадут в «Результаты мер».'
      }
      footer={
        <>
          <Button variant="outline" onClick={close} disabled={pending}>
            Отмена
          </Button>
          <Button
            variant={kind === 'reject' || kind === 'cancel' ? 'danger' : 'primary'}
            loading={pending}
            onClick={submit}
          >
            {kind === 'approve' ? 'Утвердить' : kind === 'over' ? 'Утвердить сверх бюджета' : kind === 'reject' ? 'Отклонить' : kind === 'cancel' ? 'Отменить действие' : 'Сохранить итог'}
          </Button>
        </>
      }
    >
      <div className="ks-col" style={{ gap: 12 }}>
        {error ? (
          <div className="ks-banner ks-banner--danger" role="alert">
            {error}
          </div>
        ) : null}

        {kind === 'done' ? (
          <Field label="Итог" required htmlFor="action-outcome">
            <select
              id="action-outcome"
              className="ks-select"
              value={outcome}
              onChange={(event) => setOutcome(event.target.value as ActionOutcome)}
            >
              {(['EFFECTIVE', 'PARTIAL', 'NOT_EFFECTIVE', 'UNKNOWN'] as const).map((code) => (
                <option key={code} value={code}>
                  {meta(OUTCOMES, code).label}
                </option>
              ))}
            </select>
          </Field>
        ) : null}

        <Field
          label="Комментарий"
          required={requiresComment}
          htmlFor="action-comment"
          error={touched ? (commentError ?? undefined) : undefined}
          hint={kind === 'approve' ? 'Необязательно: например, условие или договорённость' : undefined}
        >
          <textarea
            id="action-comment"
            className={`ks-textarea${touched && commentError ? ' ks-textarea--error' : ''}`}
            value={comment}
            onChange={(event) => setComment(event.target.value)}
            placeholder={kind === 'reject' ? 'Почему отклоняем и что сделать вместо этого' : 'Комментарий для журнала'}
            rows={3}
          />
        </Field>

        {action.amount && kind !== 'done' ? (
          <p className="ks-xs">
            Сумма действия — {money(action.amount, action.currency ?? 'KGS')}. Утверждение премии резервирует её в
            бюджете.
          </p>
        ) : null}
      </div>
    </Modal>
  )
}

function Meta({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className={styles.metaItem}>
      <span className="ks-micro">{label}</span>
      <span className="ks-sm">{value}</span>
    </div>
  )
}

function BasisRow({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className={styles.basisRow}>
      <dt>{label}</dt>
      <dd>{value}</dd>
    </div>
  )
}

function eventComment(payload: unknown): string | null {
  if (!payload || typeof payload !== 'object') return null
  const record = payload as Record<string, unknown>
  for (const key of ['comment', 'reason', 'forceReason']) {
    const value = record[key]
    if (typeof value === 'string' && value.trim()) return value
  }
  return null
}
