import { useMemo, useState } from 'react'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { useAuth } from '@/app/auth'
import {
  useBlockUser,
  useChangeUserRole,
  useEmployees,
  useInviteUser,
  useResetPassword,
  useUsers,
} from '@/api/hooks'
import type { InviteUserInput, Role } from '@/api/types'
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Modal,
  Skeleton,
  useConfirm,
  useToast,
} from '@/design/ui'
import { GRADES, ROLES, USER_STATUSES, formatDate, meta, plural } from '@/shared/enums'
import { errorText } from '@/shared/errors'
import styles from './UsersPage.module.css'

const ROLE_LIST: Role[] = ['OWNER', 'HR', 'MANAGER', 'EMPLOYEE']
const GRADE_LIST = ['JUNIOR', 'MIDDLE', 'SENIOR', 'LEAD'] as const

const inviteSchema = z
  .object({
    fullName: z.string().trim().min(2, 'Укажите ФИО'),
    email: z.string().trim().email('Укажите корректный e-mail'),
    role: z.enum(['OWNER', 'HR', 'MANAGER', 'EMPLOYEE']),
    managerId: z.string(),
    departmentId: z.string(),
    position: z.string(),
    grade: z.enum(GRADE_LIST),
    salary: z.string().refine((value) => !value || Number(value) >= 0, 'Сумма не может быть отрицательной'),
    hireDate: z.string(),
  })
  .refine((value) => (value.role === 'EMPLOYEE' || value.role === 'MANAGER' ? Boolean(value.managerId) : true), {
    path: ['managerId'],
    message: 'Для роли «Сотрудник» и «Руководитель» руководитель обязателен',
  })

type InviteForm = z.infer<typeof inviteSchema>

interface LinkState {
  title: string
  description: string
  path: string
}

/** UX-HR-7: пользователи, приглашение, блокировка, роль, сброс пароля (почта может быть отключена). */
export function UsersPage() {
  const { me, has } = useAuth()
  const users = useUsers()
  const employees = useEmployees({ size: 100, status: 'ACTIVE' })
  const block = useBlockUser()
  const changeRole = useChangeUserRole()
  const resetPassword = useResetPassword()
  const toast = useToast()
  const confirm = useConfirm()

  const [inviteOpen, setInviteOpen] = useState(false)
  const [link, setLink] = useState<LinkState | null>(null)
  const [roleDraft, setRoleDraft] = useState<Record<string, Role>>({})

  const clearRoleDraft = (userId: string) => {
    setRoleDraft((current) => {
      const next = { ...current }
      delete next[userId]
      return next
    })
  }

  const employeeOptions = useMemo(
    () => (employees.data?.items ?? []).map((employee) => ({ id: employee.id, name: employee.fullName })),
    [employees.data],
  )

  const askBlock = (userId: string, name: string, blocked: boolean) => {
    confirm.confirm({
      title: blocked ? `Заблокировать ${name}?` : `Разблокировать ${name}?`,
      description: blocked
        ? 'Пользователь не сможет войти в систему. Данные сотрудника и история сохранятся. Разблокировать можно в любой момент.'
        : 'Пользователь снова сможет входить в систему со своим паролем.',
      confirmLabel: blocked ? 'Заблокировать' : 'Разблокировать',
      danger: blocked,
      onConfirm: () =>
        block.mutate(
          { userId, blocked },
          {
            onSuccess: () => toast.push(blocked ? 'Пользователь заблокирован' : 'Пользователь разблокирован', 'success'),
            onError: (error) => toast.push(errorText(error), 'error'),
          },
        ),
    })
  }

  const askRole = (userId: string, name: string, role: Role, currentRole: Role) => {
    if (role === currentRole) return
    confirm.confirm({
      title: `Сменить роль: ${name}?`,
      description: `Новая роль — «${meta(ROLES, role).label}». Права доступа изменятся сразу: меню и доступные разделы пересоберутся из permissions.`,
      confirmLabel: 'Сменить роль',
      onCancel: () => clearRoleDraft(userId),
      onConfirm: () =>
        changeRole.mutate(
          { userId, role },
          {
            onSuccess: () => toast.push('Роль изменена', 'success'),
            onError: (error) => {
              clearRoleDraft(userId)
              toast.push(errorText(error), 'error')
            },
          },
        ),
    })
  }

  const askReset = (userId: string, name: string) => {
    resetPassword.mutate(userId, {
      onSuccess: (response) =>
        setLink({
          title: 'Ссылка для сброса пароля',
          description: `Одноразовая ссылка для ${name} действует 24 часа. Почта ${me?.features.mailEnabled ? 'отправлена, ссылку можно передать и вручную' : 'отключена — передайте ссылку лично и не публикуйте её в общих каналах'}.`,
          path: response.path,
        }),
      onError: (error) => toast.push(errorText(error), 'error'),
    })
  }

  const items = users.data ?? []

  return (
    <div className={styles.page}>
      <div className={styles.sectionHead}>
        <div className="ks-col" style={{ gap: 2 }}>
          <div className="ks-row" style={{ gap: 8 }}>
            <h2 className="ks-h1" style={{ fontSize: 22 }}>
              Пользователи
            </h2>
            <Badge tone="outline">
              {items.length} {plural(items.length, 'учётная запись', 'учётные записи', 'учётных записей')}
            </Badge>
          </div>
          <p className="ks-sm ks-muted">
            Учётные записи организации: приглашение, блокировка, роль и сброс пароля. Блокировка используется вместо
            удаления.
          </p>
        </div>
        {has('user.manage') ? (
          <Button size="sm" onClick={() => setInviteOpen(true)}>
            Пригласить
          </Button>
        ) : null}
      </div>

      {users.isLoading ? (
        <Card>
          <div className="ks-col" style={{ gap: 8 }} aria-busy>
            {[0, 1, 2, 3].map((index) => (
              <Skeleton key={index} height={38} />
            ))}
          </div>
        </Card>
      ) : users.isError ? (
        <ErrorState
          title="Не удалось загрузить пользователей"
          message={errorText(users.error)}
          onRetry={() => void users.refetch()}
        />
      ) : items.length === 0 ? (
        <EmptyState
          icon="☺"
          title="Пользователей нет"
          description="Пригласите первого пользователя: он получит одноразовую ссылку активации и задаст пароль сам."
          action={<Button size="sm" onClick={() => setInviteOpen(true)}>Пригласить</Button>}
        />
      ) : (
        <Card tight>
          <div className="ks-table-wrap">
            <table className="ks-table" aria-label="Пользователи организации">
              <thead>
                <tr>
                  <th scope="col">Пользователь</th>
                  <th scope="col">Роль</th>
                  <th scope="col">Статус</th>
                  <th scope="col">Последний вход</th>
                  <th scope="col" className={styles.actionsHead}>
                    Действия
                  </th>
                </tr>
              </thead>
              <tbody>
                {items.map((user) => {
                  const isSelf = user.id === me?.user.id
                  const blocked = user.status === 'BLOCKED'
                  return (
                    <tr key={user.id}>
                      <td>
                        <div className={styles.person}>
                          <span className={styles.name}>{user.fullName}</span>
                          <span className="ks-xs">{user.email}</span>
                        </div>
                      </td>
                      <td>
                        <select
                          className="ks-select"
                          style={{ width: 150, minHeight: 30, fontSize: 12.5 }}
                          value={roleDraft[user.id] ?? user.role}
                          aria-label={`Роль пользователя ${user.fullName}`}
                          disabled={isSelf || changeRole.isPending}
                          onChange={(event) => {
                            const next = event.target.value as Role
                            setRoleDraft((current) => ({ ...current, [user.id]: next }))
                            askRole(user.id, user.fullName, next, user.role)
                          }}
                        >
                          {ROLE_LIST.map((role) => (
                            <option key={role} value={role}>
                              {meta(ROLES, role).label}
                            </option>
                          ))}
                        </select>
                      </td>
                      <td>
                        <Badge tone={meta(USER_STATUSES, user.status).tone}>{meta(USER_STATUSES, user.status).label}</Badge>
                      </td>
                      <td className="ks-nums">{user.lastLoginAt ? formatDate(user.lastLoginAt, true) : '—'}</td>
                      <td>
                        <div className={styles.actions}>
                          <Button
                            variant="outline"
                            size="sm"
                            disabled={isSelf || block.isPending}
                            onClick={() => askBlock(user.id, user.fullName, !blocked)}
                          >
                            {blocked ? 'Разблокировать' : 'Заблокировать'}
                          </Button>
                          <Button
                            variant="ghost"
                            size="sm"
                            loading={resetPassword.isPending && resetPassword.variables === user.id}
                            onClick={() => askReset(user.id, user.fullName)}
                          >
                            Сбросить пароль
                          </Button>
                          {isSelf ? <span className="ks-xs">это вы</span> : null}
                        </div>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        </Card>
      )}

      <p className="ks-xs">
        Нельзя заблокировать себя и снять права у последнего активного HR или владельца — сервер вернёт понятную ошибку.
        Каждая операция записывается в журнал аудита.
      </p>

      {inviteOpen ? (
        <InviteDialog
          employees={employeeOptions}
          mailEnabled={Boolean(me?.features.mailEnabled)}
          onClose={() => setInviteOpen(false)}
          onInvited={(result, fullName) => {
            setInviteOpen(false)
            setLink({
              title: 'Приглашение создано',
              description: `Ссылка активации для ${fullName} действует 7 дней и одноразовая. Почта ${
                me?.features.mailEnabled ? 'отправлена, ссылку можно передать и вручную' : 'отключена — передайте ссылку лично'
              }.`,
              path: result.activationPath,
            })
          }}
        />
      ) : null}

      {link ? <LinkDialog state={link} onClose={() => setLink(null)} onToast={(message) => toast.push(message, 'success')} /> : null}
      {confirm.node}
    </div>
  )
}

function InviteDialog({
  employees,
  mailEnabled,
  onClose,
  onInvited,
}: {
  employees: { id: string; name: string }[]
  mailEnabled: boolean
  onClose: () => void
  onInvited: (result: { userId: string; employeeId: string; activationPath: string }, fullName: string) => void
}) {
  const invite = useInviteUser()
  const toast = useToast()
  const [submitError, setSubmitError] = useState<string | null>(null)

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<InviteForm>({
    resolver: zodResolver(inviteSchema),
    defaultValues: {
      fullName: '',
      email: '',
      role: 'EMPLOYEE',
      managerId: '',
      departmentId: '',
      position: '',
      grade: 'MIDDLE',
      salary: '',
      hireDate: '',
    },
  })

  const [role, setRole] = useState<Role>('EMPLOYEE')
  const managerRequired = role === 'EMPLOYEE' || role === 'MANAGER'

  const submit = handleSubmit(async (values) => {
    setSubmitError(null)
    const body: InviteUserInput = {
      fullName: values.fullName.trim(),
      email: values.email.trim(),
      role: values.role,
      managerId: values.managerId || undefined,
      departmentId: values.departmentId || undefined,
      position: values.position.trim() || undefined,
      grade: values.grade,
      salary: values.salary ? Number(values.salary) : undefined,
      hireDate: values.hireDate || undefined,
    }
    try {
      const result = await invite.mutateAsync(body)
      toast.push('Приглашение создано', 'success')
      onInvited(result, values.fullName.trim())
    } catch (error) {
      setSubmitError(errorText(error))
    }
  })

  return (
    <Modal
      open
      onClose={onClose}
      title="Пригласить пользователя"
      description="Создаются учётная запись и карточка сотрудника одновременно. Руководитель обязателен для ролей «Сотрудник» и «Руководитель»."
      footer={
        <>
          <Button type="button" variant="outline" onClick={onClose}>
            Отмена
          </Button>
          <Button type="submit" form="invite-form" loading={isSubmitting}>
            Пригласить
          </Button>
        </>
      }
    >
      <form id="invite-form" onSubmit={submit} noValidate className="ks-col" style={{ gap: 12 }}>
        <div className={styles.formRow}>
          <Field label="ФИО" required htmlFor="invite-name" error={errors.fullName?.message}>
            <input id="invite-name" className="ks-input" autoFocus {...register('fullName')} />
          </Field>
          <Field label="Рабочая почта" required htmlFor="invite-email" error={errors.email?.message}>
            <input id="invite-email" className="ks-input" type="email" autoComplete="off" {...register('email')} />
          </Field>
        </div>

        <div className={styles.formRow}>
          <Field label="Роль" required htmlFor="invite-role" error={errors.role?.message}>
            <select
              id="invite-role"
              className="ks-select"
              {...register('role', { onChange: (event) => setRole(event.target.value as Role) })}
            >
              {ROLE_LIST.map((value) => (
                <option key={value} value={value}>
                  {meta(ROLES, value).label}
                </option>
              ))}
            </select>
          </Field>
          <Field
            label="Руководитель"
            required={managerRequired}
            htmlFor="invite-manager"
            error={errors.managerId?.message}
            hint={managerRequired ? undefined : 'Для владельца и HR не обязателен'}
          >
            <select id="invite-manager" className="ks-select" {...register('managerId')}>
              <option value="">Не выбран</option>
              {employees.map((employee) => (
                <option key={employee.id} value={employee.id}>
                  {employee.name}
                </option>
              ))}
            </select>
          </Field>
        </div>

        <div className={styles.formRow}>
          <Field label="Должность" htmlFor="invite-position">
            <input id="invite-position" className="ks-input" placeholder="Например, аналитик" {...register('position')} />
          </Field>
          <Field label="Грейд" htmlFor="invite-grade">
            <select id="invite-grade" className="ks-select" {...register('grade')}>
              {GRADE_LIST.map((value) => (
                <option key={value} value={value}>
                  {meta(GRADES, value).label}
                </option>
              ))}
            </select>
          </Field>
        </div>

        <div className={styles.formRow}>
          <Field label="Оклад" htmlFor="invite-salary" error={errors.salary?.message} hint="Видят владелец, HR и сам сотрудник">
            <input id="invite-salary" className="ks-input" inputMode="decimal" {...register('salary')} />
          </Field>
          <Field label="Дата приёма" htmlFor="invite-hire">
            <input id="invite-hire" className="ks-input" type="date" {...register('hireDate')} />
          </Field>
        </div>

        {!mailEnabled ? (
          <div className="ks-banner ks-banner--brand">
            Почта отключена: после создания вы увидите одноразовую ссылку активации и сможете скопировать её.
          </div>
        ) : null}

        {submitError ? (
          <div className="ks-banner ks-banner--danger" role="alert">
            {submitError}
          </div>
        ) : null}
      </form>
    </Modal>
  )
}

function LinkDialog({
  state,
  onClose,
  onToast,
}: {
  state: LinkState
  onClose: () => void
  onToast: (message: string) => void
}) {
  const url = absoluteLink(state.path)
  const [copied, setCopied] = useState(false)

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(url)
      setCopied(true)
      onToast('Ссылка скопирована')
    } catch {
      setCopied(false)
      onToast('Не удалось скопировать автоматически — выделите ссылку вручную')
    }
  }

  return (
    <Modal
      open
      onClose={onClose}
      title={state.title}
      description={state.description}
      footer={
        <>
          <Button variant="outline" onClick={onClose}>
            Закрыть
          </Button>
          <Button onClick={() => void copy()}>{copied ? 'Скопировано' : 'Скопировать'}</Button>
        </>
      }
    >
      <div className="ks-col" style={{ gap: 8 }}>
        <label className="ks-field__label" htmlFor="invite-link">
          Одноразовая ссылка
        </label>
        <input
          id="invite-link"
          className="ks-input"
          readOnly
          value={url}
          onFocus={(event) => event.target.select()}
          aria-describedby="invite-link-hint"
        />
        <span className="ks-xs" id="invite-link-hint">
          Ссылка даёт доступ к заданию пароля. Не публикуйте её в общих каналах и не пересылайте третьим лицам.
        </span>
      </div>
    </Modal>
  )
}

function absoluteLink(path: string): string {
  if (/^https?:\/\//.test(path)) return path
  const normalized = path.startsWith('/app/') || path === '/app' ? path : `/app${path.startsWith('/') ? '' : '/'}${path}`
  return `${window.location.origin}${normalized}`
}
