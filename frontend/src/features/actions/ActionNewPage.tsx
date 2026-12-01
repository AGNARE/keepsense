import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { ApiError } from '@/api/client'
import { Can, useAuth } from '@/app/auth'
import {
  useActionTypes,
  useCreateAction,
  useEmployee,
  useEmployeeRecommendation,
  useEmployees,
  useRiskCard,
} from '@/api/hooks'
import type { ActionType, CreateActionInput, RewardLevel } from '@/api/types'
import {
  AiBadge,
  Badge,
  Button,
  Card,
  EnumBadge,
  Field,
  LinkButton,
  PageHeader,
  Segmented,
  Skeleton,
  useConfirm,
  useToast,
} from '@/design/ui'
import {
  ALGORITHMS,
  ACTION_TYPES,
  FEATURE_ORDER,
  REWARD_LEVELS,
  RISK_LEVELS,
  SEGMENTS,
  formatDate,
  meta,
} from '@/shared/enums'
import { addDaysIso, todayIso } from '@/shared/dates'
import { errorText } from '@/shared/errors'
import { useUrlState } from '@/shared/url'
import styles from './ActionNewPage.module.css'

const actionSchema = z
  .object({
    type: z.enum(['RETENTION_MEASURE', 'BONUS']),
    measureTypeCode: z.string(),
    title: z.string().trim().min(3, 'Название — не короче 3 символов').max(300, 'Не длиннее 300 символов'),
    description: z
      .string()
      .trim()
      .min(10, 'Обоснование — не короче 10 символов')
      .max(4000, 'Не длиннее 4000 символов'),
    responsibleId: z.string(),
    dueDate: z.string().min(1, 'Укажите срок исполнения'),
    rewardLevel: z.enum(['S', 'M', 'L']),
  })
  .refine((value) => value.type !== 'RETENTION_MEASURE' || value.measureTypeCode.length > 0, {
    path: ['measureTypeCode'],
    message: 'Выберите вид меры',
  })

type ActionForm = z.infer<typeof actionSchema>

/** UX-HR-5n / FR-ACT-2: форма предложения с предзаполнением из карточки и рекомендации. */
export function ActionNewPage() {
  const { params, update } = useUrlState()
  const { has, me } = useAuth()
  const navigate = useNavigate()
  const toast = useToast()

  const employeeId = params.get('employee') ?? ''
  const employee = useEmployee(employeeId || undefined)
  const recommendation = useEmployeeRecommendation(has('reco.read') ? employeeId || undefined : undefined)
  const risk = useRiskCard(has('risk.read') ? employeeId || undefined : undefined)
  const actionTypes = useActionTypes(has('action.propose'))
  const employees = useEmployees({ size: 100, status: 'ACTIVE' }, has('employee.read'))
  const create = useCreateAction()

  const [idempotencyKey, setIdempotencyKey] = useState(uuid)
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [duplicate, setDuplicate] = useState(false)
  const [forceReason, setForceReason] = useState('')
  const [forceError, setForceError] = useState<string | null>(null)
  const initialised = useRef(false)
  const recoApplied = useRef(false)
  const submitted = useRef(false)
  const confirm = useConfirm()

  const {
    register,
    handleSubmit,
    reset,
    watch,
    setValue,
    formState: { errors, isSubmitting, isDirty },
  } = useForm<ActionForm>({
    resolver: zodResolver(actionSchema),
    defaultValues: {
      type: 'RETENTION_MEASURE',
      measureTypeCode: '',
      title: '',
      description: '',
      responsibleId: '',
      dueDate: addDaysIso(todayIso(), 14),
      rewardLevel: 'M',
    },
  })

  const type = watch('type')
  const rewardLevel = watch('rewardLevel')
  const description = watch('description')

  useEffect(() => {
    if (!employee.data) return
    const reco = recommendation.data
    // Рекомендация приходит отдельным запросом: если пользователь ещё ничего не менял — подставляем её.
    if (initialised.current && (isDirty || !reco || recoApplied.current)) return
    const suggestedType: ActionType =
      reco?.segment === 'REWARD' || reco?.segment === 'RETAIN_PRIORITY' ? 'BONUS' : 'RETENTION_MEASURE'
    const measureTitle = reco?.suggestedActions?.[0] ?? ''
    reset({
      type: suggestedType,
      measureTypeCode: '',
      title:
        suggestedType === 'BONUS'
          ? `Поощрение: ${employee.data.fullName}`
          : `Мера удержания${measureTitle ? `: ${measureTitle}` : ''}`,
      description: reco ? `Основание: ${reco.title ?? meta(SEGMENTS, reco.segment).label}. ${reco.text}` : '',
      responsibleId: employee.data.managerId ?? me?.user.employeeId ?? '',
      dueDate: addDaysIso(todayIso(), 14),
      rewardLevel: reco?.suggestedRewardLevel ?? 'M',
    })
    initialised.current = true
    recoApplied.current = Boolean(reco)
  }, [employee.data, recommendation.data, isDirty, me, reset])

  const dirty = isDirty && !submitted.current

  // Защита от потери данных при закрытии вкладки/перезагрузке (ТЗ 10.9).
  useEffect(() => {
    if (!dirty) return
    const handler = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      event.returnValue = ''
    }
    window.addEventListener('beforeunload', handler)
    return () => window.removeEventListener('beforeunload', handler)
  }, [dirty])

  // Переход по внутренней ссылке (меню, крошки) тоже не должен молча терять черновик.
  useEffect(() => {
    if (!dirty) return
    const onClick = (event: MouseEvent) => {
      const anchor = (event.target as HTMLElement | null)?.closest('a[href]')
      if (!anchor) return
      const href = anchor.getAttribute('href') ?? ''
      if (!href.startsWith('/') || href.startsWith('/actions/new')) return
      event.preventDefault()
      event.stopPropagation()
      confirm.confirm({
        title: 'Выйти без сохранения?',
        description: 'Черновик предложения не сохраняется. Данные формы будут потеряны.',
        confirmLabel: 'Выйти без сохранения',
        danger: true,
        onConfirm: () => navigate(href),
      })
    }
    document.addEventListener('click', onClick, true)
    return () => document.removeEventListener('click', onClick, true)
  }, [dirty, confirm, navigate])

  const submit = handleSubmit(async (values) => {
    setSubmitError(null)
    setForceError(null)
    if (duplicate && forceReason.trim().length < 5) {
      setForceError('Опишите, почему нужно второе действие, — не короче 5 символов')
      return
    }
    const body: CreateActionInput = {
      employeeId,
      type: values.type,
      measureTypeCode: values.type === 'RETENTION_MEASURE' ? values.measureTypeCode : undefined,
      title: values.title.trim(),
      description: values.description.trim(),
      responsibleId: values.responsibleId || undefined,
      dueDate: values.dueDate || undefined,
      rewardLevel: values.type === 'BONUS' ? values.rewardLevel : undefined,
      force: duplicate || undefined,
      forceReason: duplicate ? forceReason.trim() : undefined,
    }
    try {
      const result = await create.mutateAsync({ body, idempotencyKey })
      submitted.current = true
      toast.push(
        result.action.status === 'APPROVED'
          ? 'Действие создано и утверждено'
          : 'Действие отправлено на согласование',
        'success',
      )
      navigate(`/actions/${result.action.id}`)
    } catch (error) {
      if (error instanceof ApiError && error.code === 'DUPLICATE_ACTION') {
        setDuplicate(true)
        // Новый ключ идемпотентности: это уже осознанно другое намерение.
        setIdempotencyKey(uuid())
        return
      }
      if (error instanceof ApiError && error.code === 'SELF_ACTION_FORBIDDEN') {
        setSubmitError('Своё предложение нельзя утвердить самостоятельно — его рассмотрит другой человек.')
        return
      }
      setSubmitError(errorText(error))
    }
  })

  if (!employeeId) {
    return (
      <div className={styles.page}>
        <PageHeader
          title="Предложение действия"
          subtitle="Форма открывается из карточки сотрудника или из рекомендации — сотрудник подставляется автоматически."
          crumbs={[{ label: 'Главная', to: '/' }, { label: 'Действия', to: '/actions' }, { label: 'Новое предложение' }]}
        />
        <Card title="Выберите сотрудника">
          <label className="ks-field__label" htmlFor="new-action-employee">
            Сотрудник
          </label>
          <select
            id="new-action-employee"
            className="ks-select"
            defaultValue=""
            onChange={(event) => update({ employee: event.target.value || null })}
          >
            <option value="">Выберите сотрудника</option>
            {(employees.data?.items ?? []).map((item) => (
              <option key={item.id} value={item.id}>
                {item.fullName}
              </option>
            ))}
          </select>
          <p className="ks-xs" style={{ marginTop: 8 }}>
            Предложение без сотрудника создать нельзя: основание фиксируется по его сигналам.
          </p>
        </Card>
      </div>
    )
  }

  if (employee.isLoading) {
    return (
      <div className="ks-col" style={{ gap: 16 }} aria-busy>
        <Skeleton height={28} width={320} />
        <Skeleton height={320} />
      </div>
    )
  }

  if (employee.isError || !employee.data) {
    return (
      <div className={styles.page}>
        <PageHeader
          title="Предложение действия"
          crumbs={[{ label: 'Главная', to: '/' }, { label: 'Действия', to: '/actions' }, { label: 'Новое предложение' }]}
        />
        <Card>
          <p className="ks-sm">Карточка сотрудника недоступна: {errorText(employee.error)}</p>
          <div style={{ marginTop: 10 }}>
            <LinkButton to="/people" variant="outline" size="sm">
              К списку людей
            </LinkButton>
          </div>
        </Card>
      </div>
    )
  }

  const person = employee.data
  const reco = recommendation.data
  const snapshot = risk.data?.snapshot
  const salaryVisible = has('salary.read')

  return (
    <div className={styles.page}>
      <PageHeader
        title="Предложение действия"
        subtitle={
          <>
            Сотрудник:{' '}
            <Link to={`/people/${person.id}?tab=signals`}>{person.fullName}</Link>
            {person.position ? ` · ${person.position}` : ''}
          </>
        }
        crumbs={[
          { label: 'Главная', to: '/' },
          { label: 'Действия', to: '/actions' },
          { label: 'Новое предложение' },
        ]}
        actions={
          <LinkButton to={`/people/${person.id}?tab=signals`} variant="outline" size="sm">
            Вернуться в карточку
          </LinkButton>
        }
      />

      <div className={styles.grid}>
        <Card title="Предложение">
          <form onSubmit={submit} noValidate className="ks-col" style={{ gap: 14 }}>
            <fieldset className={styles.fieldset}>
              <legend className="ks-field__label">Тип</legend>
              <Segmented
                label="Тип действия"
                items={[
                  { id: 'RETENTION_MEASURE', label: meta(ACTION_TYPES, 'RETENTION_MEASURE').label },
                  { id: 'BONUS', label: meta(ACTION_TYPES, 'BONUS').label },
                ]}
                value={type}
                onChange={(value) => setValue('type', value as ActionType, { shouldDirty: true })}
              />
              <span className="ks-xs">
                Мера удержания не расходует бюджет; поощрение резервирует сумму из бюджета мотивации.
              </span>
            </fieldset>

            {type === 'RETENTION_MEASURE' ? (
              <Field
                label="Вид меры"
                required
                htmlFor="action-measure"
                error={errors.measureTypeCode?.message}
                hint={actionTypes.isError ? 'Справочник мер недоступен — обновите страницу' : undefined}
              >
                <select id="action-measure" className="ks-select" {...register('measureTypeCode')}>
                  <option value="">Выберите вид меры</option>
                  {(actionTypes.data ?? []).map((item) => (
                    <option key={item.code} value={item.code}>
                      {item.title}
                    </option>
                  ))}
                </select>
              </Field>
            ) : (
              <fieldset className={styles.fieldset}>
                <legend className="ks-field__label">Уровень поощрения</legend>
                <Segmented
                  label="Уровень поощрения"
                  items={(['S', 'M', 'L'] as RewardLevel[]).map((level) => ({
                    id: level,
                    label: meta(REWARD_LEVELS, level).label,
                  }))}
                  value={rewardLevel}
                  onChange={(value) => setValue('rewardLevel', value as RewardLevel, { shouldDirty: true })}
                />
                <span className="ks-xs">
                  {salaryVisible
                    ? 'Процент от оклада: сумму рассчитывает сервер с учётом ограничений организации.'
                    : 'Руководитель выбирает уровень, сумму рассчитывает сервер — сумма вам не показывается.'}
                </span>
              </fieldset>
            )}

            <Field label="Название" required htmlFor="action-title" error={errors.title?.message}>
              <input id="action-title" className="ks-input" maxLength={300} {...register('title')} />
            </Field>

            <Field
              label="Обоснование"
              required
              htmlFor="action-description"
              error={errors.description?.message}
              hint={`${description.trim().length} из 4000 символов · попадёт в журнал и основание действия`}
            >
              <textarea
                id="action-description"
                className={`ks-textarea${errors.description ? ' ks-textarea--error' : ''}`}
                rows={4}
                maxLength={4000}
                {...register('description')}
              />
            </Field>

            <div className={styles.row2}>
              <Field label="Ответственный" htmlFor="action-responsible" hint="Кто исполнит меру или подтвердит выплату">
                <select id="action-responsible" className="ks-select" {...register('responsibleId')}>
                  <option value="">Не выбран</option>
                  {(employees.data?.items ?? []).map((item) => (
                    <option key={item.id} value={item.id}>
                      {item.fullName}
                    </option>
                  ))}
                </select>
              </Field>

              <Field label="Срок" required htmlFor="action-due" error={errors.dueDate?.message}>
                <input id="action-due" className="ks-input" type="date" {...register('dueDate')} />
              </Field>
            </div>

            {type === 'BONUS' ? (
              salaryVisible ? (
                <Field
                  label="Расчётная сумма"
                  htmlFor="action-amount"
                  hint="Считает сервер: оклад × процент уровня, с ограничением максимальной доли. Изменить сумму вручную нельзя."
                >
                  <input id="action-amount" className="ks-input" readOnly value="Рассчитает сервер" />
                </Field>
              ) : (
                <div className="ks-banner ks-banner--brand">
                  Сумму премии рассчитывает сервер и показывается только владельцу и HR. Вы предлагаете уровень{' '}
                  {meta(REWARD_LEVELS, rewardLevel).label} и обоснование.
                </div>
              )
            ) : null}

            {duplicate ? (
              <div className="ks-banner ks-banner--warn">
                <div className="ks-col" style={{ gap: 8 }}>
                  <strong>По сотруднику уже есть активное действие этого типа</strong>
                  <span className="ks-sm">
                    Если второе действие действительно нужно, опишите причину — она попадёт в журнал.
                  </span>
                  <label className="ks-field__label" htmlFor="action-force-reason">
                    Причина
                  </label>
                  <textarea
                    id="action-force-reason"
                    className={`ks-textarea${forceError ? ' ks-textarea--error' : ''}`}
                    rows={2}
                    value={forceReason}
                    onChange={(event) => setForceReason(event.target.value)}
                  />
                  {forceError ? (
                    <span className="ks-field__error" role="alert">
                      {forceError}
                    </span>
                  ) : null}
                </div>
              </div>
            ) : null}

            {submitError ? (
              <div className="ks-banner ks-banner--danger" role="alert">
                {submitError}
              </div>
            ) : null}

            <div className={styles.submitRow}>
              <Button type="submit" loading={isSubmitting || create.isPending}>
                {duplicate ? 'Создать ещё одно' : type === 'BONUS' ? 'Отправить на согласование' : 'Отправить предложение'}
              </Button>
              <Button
                type="button"
                variant="ghost"
                onClick={() => {
                  if (!dirty) {
                    navigate('/actions')
                    return
                  }
                  confirm.confirm({
                    title: 'Выйти без сохранения?',
                    description: 'Черновик предложения не сохраняется. Данные формы будут потеряны.',
                    confirmLabel: 'Выйти без сохранения',
                    danger: true,
                    onConfirm: () => navigate('/actions'),
                  })
                }}
              >
                Отмена
              </Button>
            </div>
          </form>
        </Card>

        <div className={styles.aside}>
          <Card title="Контекст">
            <div className="ks-col" style={{ gap: 8 }}>
              <Link to={`/people/${person.id}?tab=signals`} className="ks-h2">
                {person.fullName}
              </Link>
              <span className="ks-xs">
                {[person.position, person.departmentName].filter(Boolean).join(' · ') || 'Должность не указана'}
              </span>
              {reco ? (
                <div className="ks-col" style={{ gap: 6 }}>
                  <span className="ks-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                    <span className="ks-micro">Рекомендация</span>
                    <AiBadge />
                    <EnumBadge dictionary={SEGMENTS} code={reco.segment} />
                  </span>
                  <p className="ks-sm">{reco.text}</p>
                  {reco.suggestedActions.length ? (
                    <div className="ks-wrap">
                      {reco.suggestedActions.map((item) => (
                        <Badge key={item} tone="outline">
                          {item}
                        </Badge>
                      ))}
                    </div>
                  ) : null}
                </div>
              ) : (
                <span className="ks-xs">Рекомендация пока не рассчитана — обоснование заполните вручную.</span>
              )}
            </div>
          </Card>

          <Card title="Основание-снимок" actions={<Badge tone="ai">фиксируется автоматически</Badge>}>
            {snapshot ? (
              <div className="ks-col" style={{ gap: 8 }}>
                <div className="ks-row" style={{ gap: 10, flexWrap: 'wrap' }}>
                  <span className="ks-nums" style={{ font: '700 24px/1 var(--font)' }}>
                    {snapshot.score === null ? '—' : snapshot.score}
                  </span>
                  <EnumBadge dictionary={RISK_LEVELS} code={snapshot.level} />
                  <span className="ks-xs">из 100</span>
                </div>
                <span className="ks-xs">
                  Покрытие {snapshot.coverage} из {FEATURE_ORDER.length} · KPI{' '}
                  {snapshot.features.kpi_score === undefined ? '—' : Math.round(snapshot.features.kpi_score)}
                </span>
                <span className="ks-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                  <EnumBadge dictionary={ALGORITHMS} code={snapshot.algorithm} />
                  <span className="ks-xs">на {formatDate(snapshot.computedAt, true)}</span>
                </span>
              </div>
            ) : (
              <p className="ks-xs">
                Снимок риска недоступен. Действие всё равно можно предложить — основание зафиксируется по данным
                сервера.
              </p>
            )}
          </Card>

          <Card title="Что будет дальше">
            <ol className={styles.steps}>
              <li>
                <span className={styles.stepIndex}>1</span>
                <span>
                  <strong>Проверка дублей</strong>
                  <span className="ks-xs">Активное действие того же типа по сотруднику блокирует создание.</span>
                </span>
              </li>
              <li>
                <span className={styles.stepIndex}>2</span>
                <span>
                  <strong>Согласование</strong>
                  <span className="ks-xs">
                    Меру без денег от HR/владельца утверждают сразу; премию — по лимиту и политике.
                  </span>
                </span>
              </li>
              <li>
                <span className={styles.stepIndex}>3</span>
                <span>
                  <strong>Исполнение и итог</strong>
                  <span className="ks-xs">После выполнения фиксируется итог, через 30/60/90 дней — динамика.</span>
                </span>
              </li>
            </ol>
          </Card>

          <Can permission="oneonone.manage">
            <Card title="Вместо премии">
              <p className="ks-xs">
                Иногда полезнее разговор. Встреча 1:1 создаётся отдельно и влияет на признак пропущенных встреч.
              </p>
              <div style={{ marginTop: 8 }}>
                <LinkButton to={`/one-on-ones?employee=${person.id}`} variant="outline" size="sm">
                  Назначить 1:1
                </LinkButton>
              </div>
            </Card>
          </Can>
        </div>
      </div>

      {confirm.node}
    </div>
  )
}

/** Локальный генератор ключа идемпотентности: защита от двойной отправки (FR-ACT-5). */
function uuid(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') return crypto.randomUUID()
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (char) => {
    const random = (Math.random() * 16) | 0
    const value = char === 'x' ? random : (random & 0x3) | 0x8
    return value.toString(16)
  })
}
