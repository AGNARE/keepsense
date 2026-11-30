import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { Can, useAuth } from '@/app/auth'
import { useArchiveProject, useCreateProject, useEmployees, useProjects } from '@/api/hooks'
import type { ProjectDto } from '@/api/types'
import {
  Badge,
  Button,
  EmptyState,
  ErrorState,
  Field,
  LinkButton,
  Modal,
  PageHeader,
  Segmented,
  Skeleton,
  useConfirm,
  useToast,
} from '@/design/ui'
import { formatRangeRu } from '@/shared/dates'
import { errorText } from '@/shared/errors'
import { plural } from '@/shared/enums'
import { enumParam, useUrlState } from '@/shared/url'
import styles from './ProjectsPage.module.css'

const STATUS_FILTERS = ['active', 'archived', 'all'] as const

const projectSchema = z
  .object({
    name: z.string().trim().min(2, 'Название — минимум 2 символа').max(120, 'Не длиннее 120 символов'),
    description: z.string().max(1000, 'Не длиннее 1000 символов'),
    ownerId: z.string(),
    plannedStart: z.string(),
    plannedEnd: z.string(),
  })
  .refine((value) => !value.plannedStart || !value.plannedEnd || value.plannedStart <= value.plannedEnd, {
    path: ['plannedEnd'],
    message: 'Дата окончания раньше даты начала',
  })

type ProjectForm = z.infer<typeof projectSchema>

/** UX-PR-1: портфель проектов, создание и архив. Фильтры и поиск — в URL. */
export function ProjectsPage() {
  const { has } = useAuth()
  const { params, update } = useUrlState()
  const filter = enumParam(params, 'status', STATUS_FILTERS, 'active')
  const query = params.get('query') ?? ''
  const [dialogOpen, setDialogOpen] = useState(false)

  const projects = useProjects({
    status: filter === 'all' ? undefined : filter === 'archived' ? 'ARCHIVED' : 'ACTIVE',
    query: query.trim() || undefined,
    size: 100,
  })
  const employees = useEmployees({ size: 100, status: 'ACTIVE' })
  const archive = useArchiveProject()
  const toast = useToast()
  const confirm = useConfirm()

  const items = projects.data?.items ?? []

  const askArchive = (project: ProjectDto) => {
    confirm.confirm({
      title: `Архивировать проект «${project.name}»?`,
      description:
        'Проект и его задачи останутся в системе, но перестанут участвовать в расчёте нагрузки. Вернуть проект из архива может HR.',
      confirmLabel: 'Архивировать',
      danger: true,
      onConfirm: () => {
        archive.mutate(project.id, {
          onSuccess: () => toast.push('Проект архивирован', 'success'),
          onError: (error) => toast.push(errorText(error), 'error'),
        })
      },
    })
  }

  return (
    <div className={styles.page}>
      <PageHeader
        title="Проекты"
        subtitle={`Портфель проектов и задач. Плановые даты и сроки — источник данных о нагрузке и выполнении в срок.`}
        crumbs={[{ label: 'Главная', to: '/' }, { label: 'Проекты' }]}
        badge={
          <Badge tone="outline">
            {projects.data
              ? `${projects.data.total} ${plural(projects.data.total, 'проект', 'проекта', 'проектов')}`
              : 'Загрузка'}
          </Badge>
        }
        actions={
          <Can permission="project.manage">
            <Button size="sm" onClick={() => setDialogOpen(true)}>
              Новый проект
            </Button>
          </Can>
        }
      />

      <div className={styles.toolbar}>
        <Segmented
          label="Статус проектов"
          items={[
            { id: 'active', label: 'Активные' },
            { id: 'archived', label: 'Архив' },
            { id: 'all', label: 'Все' },
          ]}
          value={filter}
          onChange={(value) => update({ status: value === 'active' ? null : value })}
        />
        <input
          className="ks-input"
          style={{ maxWidth: 300, minHeight: 34 }}
          type="search"
          value={query}
          placeholder="Название проекта"
          aria-label="Поиск проекта"
          onChange={(event) => update({ query: event.target.value || null })}
        />
        <span className="ks-grow" />
        <span className="ks-xs">Доска и план-график доступны из карточки проекта.</span>
      </div>

      {projects.isLoading ? (
        <div className={styles.grid} aria-busy>
          {[0, 1, 2].map((index) => (
            <Skeleton key={index} height={186} />
          ))}
        </div>
      ) : projects.isError ? (
        <ErrorState
          title="Не удалось загрузить проекты"
          message={errorText(projects.error)}
          onRetry={() => void projects.refetch()}
        />
      ) : items.length === 0 ? (
        query ? (
          <EmptyState
            icon="⌕"
            title="Проекты не найдены"
            description={`По запросу «${query}» ничего нет. Попробуйте другое название или выберите другой статус.`}
            action={
              <Button variant="outline" size="sm" onClick={() => update({ query: null })}>
                Сбросить поиск
              </Button>
            }
          />
        ) : filter === 'archived' ? (
          <EmptyState icon="▤" title="Архив пуст" description="В архиве пока нет проектов. Сюда попадают завершённые проекты." />
        ) : (
          <EmptyState
            icon="▤"
            title="Проектов пока нет"
            description="Создайте первый проект — в нём появятся задачи, а их сроки и оценки станут источником данных о нагрузке."
            action={
              <Can permission="project.manage">
                <Button size="sm" onClick={() => setDialogOpen(true)}>
                  Создать проект
                </Button>
              </Can>
            }
          />
        )
      ) : (
        <div className={styles.grid}>
          {items.map((project) => (
            <article key={project.id} className={styles.card}>
              <div className={styles.cardHead}>
                <div className="ks-col" style={{ gap: 3, minWidth: 0 }}>
                  <Link to={`/projects/${project.id}`} className={styles.title}>
                    {project.name}
                  </Link>
                  <span className="ks-xs">
                    {project.ownerName ? `Владелец: ${project.ownerName}` : 'Владелец не указан'}
                  </span>
                </div>
                {project.status === 'ARCHIVED' ? <Badge tone="neutral">Архив</Badge> : <Badge tone="ok">Активен</Badge>}
              </div>

              <p className={styles.description}>
                {project.description?.trim() || 'Описание не заполнено.'}
              </p>

              <div className={styles.meta}>
                <span>
                  <span className="ks-micro">Срок</span>
                  <span className="ks-nums">{formatRangeRu(project.plannedStart, project.plannedEnd)}</span>
                </span>
                <span>
                  <span className="ks-micro">Задачи</span>
                  <span className="ks-nums">
                    {project.totalTasks === undefined ? '—' : `${project.openTasks ?? 0} открыто из ${project.totalTasks}`}
                  </span>
                </span>
                <span>
                  <span className="ks-micro">Участники</span>
                  <span className="ks-nums">{project.members?.length ?? 0}</span>
                </span>
              </div>

              <div className={styles.cardActions}>
                <LinkButton to={`/projects/${project.id}`} size="sm">
                  Доска
                </LinkButton>
                <LinkButton to={`/projects/${project.id}/timeline`} variant="outline" size="sm">
                  План-график
                </LinkButton>
                <span className="ks-grow" />
                {has('project.manage') && project.status !== 'ARCHIVED' ? (
                  <Button variant="ghost" size="sm" onClick={() => askArchive(project)}>
                    В архив
                  </Button>
                ) : null}
              </div>
            </article>
          ))}
        </div>
      )}

      {dialogOpen ? (
        <CreateProjectDialog
          employees={(employees.data?.items ?? []).map((employee) => ({ id: employee.id, name: employee.fullName }))}
          onClose={() => setDialogOpen(false)}
        />
      ) : null}
      {confirm.node}
    </div>
  )
}

function CreateProjectDialog({
  employees,
  onClose,
}: {
  employees: { id: string; name: string }[]
  onClose: () => void
}) {
  const create = useCreateProject()
  const toast = useToast()
  const [memberIds, setMemberIds] = useState<string[]>([])
  const [submitError, setSubmitError] = useState<string | null>(null)

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<ProjectForm>({
    resolver: zodResolver(projectSchema),
    defaultValues: { name: '', description: '', ownerId: '', plannedStart: '', plannedEnd: '' },
  })

  const submit = handleSubmit(async (values) => {
    setSubmitError(null)
    try {
      await create.mutateAsync({
        name: values.name.trim(),
        description: values.description.trim() || undefined,
        ownerId: values.ownerId || undefined,
        memberIds,
        plannedStart: values.plannedStart || undefined,
        plannedEnd: values.plannedEnd || undefined,
      })
      toast.push('Проект создан', 'success')
      onClose()
    } catch (error) {
      setSubmitError(errorText(error))
    }
  })

  return (
    <Modal
      open
      onClose={onClose}
      title="Новый проект"
      description="Проект создаётся активным. Участники нужны для доски и расчёта нагрузки."
      footer={
        <>
          <Button type="button" variant="outline" onClick={onClose}>
            Отмена
          </Button>
          <Button type="submit" form="create-project-form" loading={isSubmitting}>
            Создать проект
          </Button>
        </>
      }
    >
      <form id="create-project-form" onSubmit={submit} noValidate className="ks-col" style={{ gap: 14 }}>
        <Field label="Название" required htmlFor="project-name" error={errors.name?.message}>
          <input id="project-name" className="ks-input" autoFocus {...register('name')} />
        </Field>

        <Field label="Описание" htmlFor="project-description" error={errors.description?.message}>
          <textarea id="project-description" className="ks-textarea" rows={3} {...register('description')} />
        </Field>

        <div className={styles.formRow}>
          <Field label="Плановое начало" htmlFor="project-start">
            <input id="project-start" className="ks-input" type="date" {...register('plannedStart')} />
          </Field>
          <Field label="Плановое окончание" htmlFor="project-end" error={errors.plannedEnd?.message}>
            <input id="project-end" className="ks-input" type="date" {...register('plannedEnd')} />
          </Field>
        </div>

        <Field label="Владелец" htmlFor="project-owner" hint="По умолчанию — вы">
          <select id="project-owner" className="ks-select" {...register('ownerId')}>
            <option value="">Я</option>
            {employees.map((employee) => (
              <option key={employee.id} value={employee.id}>
                {employee.name}
              </option>
            ))}
          </select>
        </Field>

        <div className="ks-col" style={{ gap: 6 }}>
          <span className="ks-field__label">Участники</span>
          <div className={styles.memberList} role="group" aria-label="Участники проекта">
            {employees.length === 0 ? (
              <span className="ks-xs">Список сотрудников недоступен.</span>
            ) : (
              employees.map((employee) => (
                <label key={employee.id} className={styles.memberItem}>
                  <input
                    type="checkbox"
                    checked={memberIds.includes(employee.id)}
                    onChange={(event) =>
                      setMemberIds((current) =>
                        event.target.checked ? [...current, employee.id] : current.filter((id) => id !== employee.id),
                      )
                    }
                  />
                  {employee.name}
                </label>
              ))
            )}
          </div>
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
