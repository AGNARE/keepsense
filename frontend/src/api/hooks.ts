import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError, downloadFile, request, uploadFile } from '@/api/client'
import type {
  AbsenceDto,
  ActionDetailResponse,
  ActionTypeDto,
  AuditEntryDto,
  BoardResponse,
  BudgetDto,
  BudgetInput,
  CreateAbsenceInput,
  CreateActionInput,
  CreateProjectInput,
  CreateTaskInput,
  CreateTimeEntryInput,
  DepartmentDto,
  EmployeeDto,
  EmployeeListParams,
  HolidayDto,
  HomeQueueResponse,
  HrActionDto,
  ImportDryRunResult,
  ImportJobDetailDto,
  ImportJobDto,
  InviteUserInput,
  InviteUserResponse,
  LinkResponse,
  MeResponse,
  MetricDto,
  MetricsResponse,
  ModelCard,
  NotificationDto,
  OneOnOneDto,
  OrgDto,
  OutcomeSummaryDto,
  PageResponse,
  ProjectDto,
  RatingDto,
  RecalcJobDto,
  RecommendationView,
  RiskCardResponse,
  RiskRadarResponse,
  RiskView,
  Role,
  SaveRatingsInput,
  SaveTimeEntryInput,
  SettingsResponse,
  SignalSnapshotView,
  SimulateResponse,
  SurveyCurrentDto,
  SurveyGroupDto,
  SurveyHiddenGroupDto,
  SurveyResultsDto,
  SurveyScheduleDto,
  SurveySubmitInput,
  SurveySubmitResultDto,
  SurveyTemplateDto,
  TaskDetailResponse,
  TaskDto,
  TaskStatus,
  TimeEntryDto,
  TimelineResponse,
  UpdateOrgInput,
  UpdateTaskInput,
  UpdateTimeEntryInput,
  UserDto,
} from '@/api/types'

/** Ключи кеша в одном месте — чтобы инвалидация была предсказуемой. */
export const keys = {
  me: ['me'] as const,
  queue: ['home', 'queue'] as const,
  employees: (params: Record<string, unknown>) => ['employees', params] as const,
  employee: (id: string) => ['employees', id] as const,
  employeeTasks: (id: string) => ['employees', id, 'tasks'] as const,
  signals: (id: string) => ['employees', id, 'signals'] as const,
  departments: ['departments'] as const,
  org: ['org'] as const,
  risk: (params: Record<string, unknown>) => ['risk', params] as const,
  riskCard: (id: string) => ['risk', id] as const,
  riskSimulation: (id: string, features: Record<string, number>) => ['risk', 'simulate', id, features] as const,
  recommendations: ['recommendations'] as const,
  actions: (params: Record<string, unknown>) => ['actions', params] as const,
  action: (id: string) => ['actions', id] as const,
  actionTypes: ['action-types'] as const,
  budgets: ['budgets'] as const,
  outcomes: (periodMonths: number) => ['outcomes', periodMonths] as const,
  projects: (params: Record<string, unknown>) => ['projects', 'list', params] as const,
  project: (id: string) => ['projects', id] as const,
  board: (id: string, params: Record<string, unknown>) => ['projects', id, 'board', params] as const,
  timeline: (id: string) => ['projects', id, 'timeline'] as const,
  task: (id: string) => ['tasks', id] as const,
  myTasks: (params: Record<string, unknown>) => ['me', 'tasks', params] as const,
  timeEntries: (params: Record<string, unknown>) => ['time-entries', params] as const,
  absences: (params: Record<string, unknown>) => ['absences', params] as const,
  ratings: (period: string) => ['ratings', period] as const,
  users: ['users'] as const,
  notifications: ['notifications'] as const,
  models: ['models'] as const,
  surveys: ['surveys'] as const,
  surveyTemplate: ['surveys', 'template'] as const,
  surveySchedule: ['surveys', 'schedule'] as const,
  surveyResults: (params: Record<string, unknown>) => ['surveys', 'results', params] as const,
  oneOnOnes: (params: Record<string, unknown>) => ['one-on-ones', params] as const,
  audit: (params: Record<string, unknown>) => ['audit', params] as const,
  imports: ['imports'] as const,
  importJob: (id: string) => ['imports', id] as const,
  metrics: (params: Record<string, unknown>) => ['metrics', 'product', params] as const,
  settings: ['settings'] as const,
  holidays: (year: number | null) => ['holidays', year ?? 'all'] as const,
  riskJob: (id: string) => ['risk', 'job', id] as const,
}

type QueryParams = Record<string, unknown>

function toQuery(params: QueryParams): string {
  const search = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value === undefined || value === null || value === '') return
    if (Array.isArray(value)) {
      value.forEach((item) => search.append(key, String(item)))
    } else {
      search.append(key, String(value))
    }
  })
  const query = search.toString()
  return query ? `?${query}` : ''
}

/**
 * Часть списков бэкенд отдаёт конвертом `{items,page,size,total}`, часть — массивом.
 * Клиент принимает оба варианта, чтобы не зависеть от версии сборки.
 */
function asPage<T>(data: PageResponse<T> | T[]): PageResponse<T> {
  if (Array.isArray(data)) {
    return { items: data, page: 0, size: data.length, total: data.length }
  }
  return data
}

/* ------------------------------ Сотрудники ------------------------------ */

export function useEmployees(params: EmployeeListParams = {}, enabled = true) {
  return useQuery({
    queryKey: keys.employees({ ...params }),
    queryFn: () =>
      request<PageResponse<EmployeeDto> | EmployeeDto[]>(`/employees${toQuery({ ...params })}`).then(asPage),
    enabled,
    placeholderData: (previous) => previous,
  })
}

export function useEmployee(id: string | undefined) {
  return useQuery({
    queryKey: keys.employee(id ?? ''),
    queryFn: () => request<EmployeeDto>(`/employees/${id}`),
    enabled: Boolean(id),
  })
}

/**
 * Задачи сотрудника для вкладки «Задачи» карточки 360.
 * Контракт `GET /employees/{id}/tasks` — расширение раздела 8.2 рядом с `/employees/{id}/signals`.
 */
export function useEmployeeTasks(id: string | undefined, params: QueryParams = {}) {
  return useQuery({
    queryKey: [...keys.employeeTasks(id ?? ''), params] as const,
    queryFn: () => request<PageResponse<TaskDto>>(`/employees/${id}/tasks${toQuery(params)}`),
    enabled: Boolean(id),
    retry: false,
  })
}

export function useSignals(employeeId: string | undefined) {
  return useQuery({
    queryKey: keys.signals(employeeId ?? ''),
    queryFn: () => request<SignalSnapshotView>(`/employees/${employeeId}/signals`),
    enabled: Boolean(employeeId),
  })
}

export function useEmployeeRecommendation(employeeId: string | undefined) {
  return useQuery({
    queryKey: ['recommendation', employeeId],
    queryFn: () => request<RecommendationView>(`/employees/${employeeId}/recommendation`),
    enabled: Boolean(employeeId),
    retry: false,
  })
}

export function useDepartments() {
  return useQuery({
    queryKey: keys.departments,
    queryFn: () => request<DepartmentDto[]>('/departments'),
    staleTime: 5 * 60_000,
  })
}

export function useOrg() {
  return useQuery({ queryKey: keys.org, queryFn: () => request<OrgDto>('/org'), staleTime: 5 * 60_000 })
}

/* --------------------------------- Риск --------------------------------- */

export function useRisk(params: QueryParams = {}) {
  return useQuery({
    queryKey: keys.risk(params),
    queryFn: () => request<RiskRadarResponse>(`/risk${toQuery(params)}`),
  })
}

export function useRiskCard(employeeId: string | undefined) {
  return useQuery({
    queryKey: keys.riskCard(employeeId ?? ''),
    queryFn: async (): Promise<RiskCardResponse> => {
      const data = await request<RiskCardResponse | RiskView>(`/risk/${employeeId}`)
      return 'snapshot' in data
        ? { snapshot: data.snapshot, history: data.history ?? [] }
        : { snapshot: data, history: [] }
    },
    enabled: Boolean(employeeId),
    retry: false,
  })
}

/** Стоимость под риском (5.11) приходит в `totals.costUnderRisk` радара — отдельный запрос не нужен. */

/**
 * «Что если» (FR-RSK-9): расчёт на сервере. `signal` из TanStack Query отменяет предыдущий запрос,
 * когда набор признаков меняется — дебаунс делает вызывающий экран.
 */
export function useRiskSimulation(
  employeeId: string | undefined,
  features: Record<string, number> | null,
  enabled = true,
) {
  return useQuery({
    queryKey: keys.riskSimulation(employeeId ?? '', features ?? {}),
    queryFn: ({ signal }) =>
      request<SimulateResponse>('/risk/simulate', {
        method: 'POST',
        body: { employeeId, features },
        signal,
      }),
    enabled: Boolean(employeeId && features) && enabled,
    retry: false,
    staleTime: 0,
    placeholderData: (previous) => previous,
  })
}

export function useRecalculate(employeeId?: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () =>
      employeeId
        ? request<{ jobId: string }>(`/risk/${employeeId}/recalculate`, { method: 'POST' })
        : request<{ jobId: string }>('/risk/recalculate', { method: 'POST' }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['risk'] })
    },
  })
}

/* ------------------------------- Действия ------------------------------- */

export function useActions(params: QueryParams = {}) {
  return useQuery({
    queryKey: keys.actions(params),
    queryFn: () =>
      request<PageResponse<HrActionDto> | HrActionDto[]>(`/actions${toQuery(params)}`).then(asPage),
    placeholderData: (previous) => previous,
  })
}

export function useAction(id: string | undefined) {
  return useQuery({
    queryKey: keys.action(id ?? ''),
    queryFn: () => request<ActionDetailResponse>(`/actions/${id}`),
    enabled: Boolean(id),
    retry: false,
  })
}

export function useActionTypes(enabled = true) {
  return useQuery({
    queryKey: keys.actionTypes,
    queryFn: () => request<ActionTypeDto[]>('/action-types'),
    enabled,
    staleTime: 10 * 60_000,
    retry: false,
  })
}

export function useActionTransition(id: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ transition, body }: { transition: string; body?: Record<string, unknown> }) =>
      request<ActionDetailResponse>(`/actions/${id}/${transition}`, { method: 'POST', body: body ?? {} }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['actions'] })
      queryClient.invalidateQueries({ queryKey: keys.action(id) })
      queryClient.invalidateQueries({ queryKey: keys.budgets })
      queryClient.invalidateQueries({ queryKey: ['outcomes'] })
      queryClient.invalidateQueries({ queryKey: keys.me })
      queryClient.invalidateQueries({ queryKey: keys.queue })
    },
  })
}

export function useCreateAction() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: CreateActionInput; idempotencyKey?: string }) =>
      request<ActionDetailResponse>('/actions', {
        method: 'POST',
        body,
        headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined,
      }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['actions'] })
      queryClient.invalidateQueries({ queryKey: keys.queue })
      queryClient.invalidateQueries({ queryKey: keys.budgets })
    },
  })
}

/* -------------------------------- Бюджет -------------------------------- */

export function useBudgets(enabled = true) {
  return useQuery({
    queryKey: keys.budgets,
    queryFn: () => request<BudgetDto[]>('/budgets'),
    enabled,
    retry: false,
  })
}

export function useCreateBudget() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: BudgetInput) => request<BudgetDto>('/budgets', { method: 'POST', body }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: keys.budgets })
      queryClient.invalidateQueries({ queryKey: ['outcomes'] })
    },
  })
}

export function useUpdateBudget() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ id, body }: { id: string; body: BudgetInput }) =>
      request<BudgetDto>(`/budgets/${id}`, { method: 'PUT', body }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: keys.budgets })
      queryClient.invalidateQueries({ queryKey: ['outcomes'] })
    },
  })
}

/* ---------------------------- Результаты мер ----------------------------- */

export function useOutcomes(periodMonths: number, enabled = true) {
  return useQuery({
    queryKey: keys.outcomes(periodMonths),
    queryFn: () => request<OutcomeSummaryDto>(`/outcomes/summary${toQuery({ period: periodMonths })}`),
    enabled,
    retry: false,
  })
}

/* ------------------------------- Проекты -------------------------------- */

export function useProjects(params: QueryParams = {}) {
  return useQuery({
    queryKey: keys.projects(params),
    queryFn: () =>
      request<PageResponse<ProjectDto> | ProjectDto[]>(`/projects${toQuery(params)}`).then(asPage),
  })
}

export function useProject(projectId: string | undefined) {
  return useQuery({
    queryKey: keys.project(projectId ?? ''),
    queryFn: () => request<ProjectDto>(`/projects/${projectId}`),
    enabled: Boolean(projectId),
  })
}

export function useBoard(projectId: string | undefined, params: QueryParams = {}) {
  return useQuery({
    queryKey: keys.board(projectId ?? '', params),
    queryFn: () => request<BoardResponse>(`/projects/${projectId}/board${toQuery(params)}`),
    enabled: Boolean(projectId),
    placeholderData: (previous) => previous,
  })
}

export function useTimeline(projectId: string | undefined) {
  return useQuery({
    queryKey: keys.timeline(projectId ?? ''),
    queryFn: () => request<TimelineResponse>(`/projects/${projectId}/timeline`),
    enabled: Boolean(projectId),
  })
}

export function useCreateProject() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: CreateProjectInput) => request<ProjectDto>('/projects', { method: 'POST', body }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['projects'] }),
  })
}

export function useArchiveProject() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (projectId: string) => request<ProjectDto>(`/projects/${projectId}/archive`, { method: 'POST' }),
    onSuccess: (project) => {
      queryClient.invalidateQueries({ queryKey: ['projects'] })
      queryClient.invalidateQueries({ queryKey: keys.project(project.id) })
    },
  })
}

export function useTask(taskId: string | undefined) {
  return useQuery({
    queryKey: keys.task(taskId ?? ''),
    queryFn: () => request<TaskDetailResponse>(`/tasks/${taskId}`),
    enabled: Boolean(taskId),
  })
}

export function useCreateTask(projectId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: CreateTaskInput) =>
      request<TaskDto>(`/projects/${projectId}/tasks`, { method: 'POST', body }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['projects', projectId] })
      queryClient.invalidateQueries({ queryKey: ['projects'] })
    },
  })
}

export function useUpdateTask(taskId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: UpdateTaskInput) => request<TaskDto>(`/tasks/${taskId}`, { method: 'PATCH', body }),
    onSuccess: (task) => {
      queryClient.invalidateQueries({ queryKey: keys.task(taskId) })
      queryClient.invalidateQueries({ queryKey: ['projects', task.projectId] })
      queryClient.invalidateQueries({ queryKey: ['me', 'tasks'] })
    },
  })
}

export function useArchiveTask(taskId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => request<TaskDto>(`/tasks/${taskId}/archive`, { method: 'POST' }),
    onSuccess: (task) => {
      queryClient.invalidateQueries({ queryKey: keys.task(taskId) })
      queryClient.invalidateQueries({ queryKey: ['projects', task.projectId] })
      queryClient.invalidateQueries({ queryKey: ['me', 'tasks'] })
    },
  })
}

/** Перенос задачи между колонками: оптимистично, с откатом при ошибке сервера (FR-PRJ-5). */
export function useMoveTask(projectId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ taskId, status, version }: { taskId: string; status: TaskStatus; version: number }) =>
      request<TaskDto>(`/tasks/${taskId}/status`, { method: 'POST', body: { status, version } }),
    onMutate: async ({ taskId, status }) => {
      const scope = { queryKey: ['projects', projectId, 'board'] as const }
      await queryClient.cancelQueries(scope)
      const snapshots = queryClient.getQueriesData<BoardResponse>(scope)
      snapshots.forEach(([queryKey, board]) => {
        if (board) queryClient.setQueryData<BoardResponse>(queryKey, moveTaskOnBoard(board, taskId, status))
      })
      return { snapshots }
    },
    onError: (_error, _variables, context) => {
      context?.snapshots.forEach(([queryKey, board]) => {
        if (board) queryClient.setQueryData(queryKey, board)
      })
    },
    onSettled: () => {
      queryClient.invalidateQueries({ queryKey: ['projects', projectId] })
      queryClient.invalidateQueries({ queryKey: ['me', 'tasks'] })
    },
  })
}

function moveTaskOnBoard(board: BoardResponse, taskId: string, status: TaskStatus): BoardResponse {
  let moved: TaskDto | undefined
  const stripped = board.columns.map((column) => {
    const found = column.tasks.find((task) => task.id === taskId)
    if (found) moved = { ...found, status }
    return { ...column, tasks: column.tasks.filter((task) => task.id !== taskId) }
  })
  if (!moved) return board
  const columns = stripped.map((column) =>
    column.status === status
      ? { ...column, tasks: [moved as TaskDto, ...column.tasks], count: column.count + 1 }
      : { ...column, count: column.tasks.length },
  )
  return { ...board, columns, total: board.total }
}

export function useMyTasks(params: QueryParams = {}) {
  return useQuery({
    queryKey: keys.myTasks(params),
    queryFn: () =>
      request<PageResponse<TaskDto> | TaskDto[]>(`/me/tasks${toQuery(params)}`).then(asPage),
    placeholderData: (previous) => previous,
  })
}

/** «Мои задачи» и карточки меняют статус через тот же эндпоинт — без знания проекта. */
export function useChangeTaskStatus() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ taskId, status, version }: { taskId: string; status: TaskStatus; version: number }) =>
      request<TaskDto>(`/tasks/${taskId}/status`, { method: 'POST', body: { status, version } }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['me', 'tasks'] })
      queryClient.invalidateQueries({ queryKey: ['tasks'] })
      queryClient.invalidateQueries({ queryKey: ['projects'] })
    },
  })
}

/* --------------------------------- Часы --------------------------------- */

export function useTimeEntries(params: QueryParams = {}) {
  return useQuery({
    queryKey: keys.timeEntries(params),
    queryFn: () =>
      request<PageResponse<TimeEntryDto> | TimeEntryDto[]>(`/time-entries${toQuery(params)}`).then(asPage),
    enabled: Boolean(params.employeeId && params.from && params.to),
    placeholderData: (previous) => previous,
  })
}

/** Одна запись часов на дату и задачу: существующая обновляется, иначе создаётся. */
export function useSaveTimeEntry() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: SaveTimeEntryInput) => {
      if (input.entryId) {
        const body: UpdateTimeEntryInput = { hours: input.hours }
        return request<TimeEntryDto>(`/time-entries/${input.entryId}`, { method: 'PUT', body })
      }
      const body: CreateTimeEntryInput = {
        employeeId: input.employeeId,
        date: input.date,
        hours: input.hours,
        source: 'MANUAL',
      }
      return request<TimeEntryDto>('/time-entries', { method: 'POST', body })
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['time-entries'] }),
  })
}

export function useAbsences(params: QueryParams = {}) {
  return useQuery({
    queryKey: keys.absences(params),
    queryFn: () =>
      request<PageResponse<AbsenceDto> | AbsenceDto[]>(`/absences${toQuery(params)}`).then(asPage),
    enabled: Boolean(params.employeeId),
    placeholderData: (previous) => previous,
  })
}

export function useCreateAbsence() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: CreateAbsenceInput) => request<AbsenceDto>('/absences', { method: 'POST', body }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['absences'] }),
  })
}

export function useDeleteAbsence() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (absenceId: string) => request<void>(`/absences/${absenceId}`, { method: 'DELETE' }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['absences'] }),
  })
}

/* -------------------------------- Оценки -------------------------------- */

export function useRatings(period: string, enabled: boolean) {
  return useQuery({
    queryKey: keys.ratings(period),
    queryFn: async (): Promise<RatingDto[]> => {
      const dated = `${period}-01`
      try {
        return await request<RatingDto[]>(`/ratings${toQuery({ period: dated })}`)
      } catch (error) {
        // Бэкенд принимает и `YYYY-MM`, и первое число месяца — пробуем второй формат.
        if (error instanceof ApiError && (error.status === 400 || error.status === 422)) {
          return request<RatingDto[]>(`/ratings${toQuery({ period })}`)
        }
        throw error
      }
    },
    enabled,
    retry: false,
  })
}

export function useSaveRatings() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (input: SaveRatingsInput) => {
      const dated = `${input.period}-01`
      try {
        return await request<RatingDto[]>(`/ratings${toQuery({ period: dated })}`, {
          method: 'PUT',
          body: { ...input, period: dated },
        })
      } catch (error) {
        if (error instanceof ApiError && (error.status === 400 || error.status === 422)) {
          return request<RatingDto[]>(`/ratings${toQuery({ period: input.period })}`, {
            method: 'PUT',
            body: input,
          })
        }
        throw error
      }
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['ratings'] })
      queryClient.invalidateQueries({ queryKey: ['employees'] })
    },
  })
}

/* ----------------------------- Пользователи ----------------------------- */

export function useUsers() {
  return useQuery({ queryKey: keys.users, queryFn: () => request<UserDto[]>('/users') })
}

export function useInviteUser() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: InviteUserInput) =>
      request<InviteUserResponse>('/users/invite', { method: 'POST', body }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: keys.users })
      queryClient.invalidateQueries({ queryKey: ['employees'] })
    },
  })
}

export function useBlockUser() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ userId, blocked }: { userId: string; blocked: boolean }) =>
      request<void>(`/users/${userId}/${blocked ? 'block' : 'unblock'}`, { method: 'POST' }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.users }),
  })
}

export function useChangeUserRole() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ userId, role }: { userId: string; role: Role }) =>
      request<void>(`/users/${userId}/role`, { method: 'POST', body: { role } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.users }),
  })
}

export function useResetPassword() {
  return useMutation({
    mutationFn: (userId: string) =>
      request<LinkResponse>(`/users/${userId}/reset-password`, { method: 'POST' }),
  })
}

/* -------------------------------- Профиль ------------------------------- */

export function useChangePassword() {
  return useMutation({
    mutationFn: (body: { currentPassword: string; newPassword: string }) =>
      request<void>('/auth/password/change', { method: 'POST', body }),
  })
}

/* ------------------------------- Очередь -------------------------------- */

export function useQueue() {
  return useQuery({
    queryKey: keys.queue,
    queryFn: () => request<HomeQueueResponse>('/home/queue'),
    retry: false,
  })
}

/* ---------------------------- Уведомления ------------------------------- */

/**
 * Уведомления. Бэкенд отдаёт конверт `{items, unreadCount}` (M5), но ранние сборки отдавали массив —
 * нормализуем оба варианта, чтобы клиент не падал на расхождении контракта.
 */
export function useNotifications() {
  return useQuery({
    queryKey: keys.notifications,
    queryFn: async () => {
      const payload = await request<NotificationDto[] | { items?: NotificationDto[] }>('/notifications')
      if (Array.isArray(payload)) return payload
      return payload?.items ?? []
    },
    refetchInterval: 60_000,
  })
}

export function useMarkNotifications() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id?: string) =>
      request<void>(id ? `/notifications/${id}/read` : '/notifications/read-all', { method: 'POST' }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.notifications }),
  })
}

/* ------------------------------- Модели ---------------------------------- */

export function useModels() {
  return useQuery({ queryKey: keys.models, queryFn: () => request<ModelCard[]>('/models') })
}

export function useSelectModel() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: { algorithm: string; recalculate: boolean }) =>
      request<void>('/models/active', { method: 'PUT', body }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: keys.models })
      queryClient.invalidateQueries({ queryKey: keys.me })
    },
  })
}

/* ------------------------- Опросы и встречи ----------------------------- */

interface RawSurveyRound {
  id?: string
  opensAt?: string
  closesAt?: string
  templateVersion?: number
  noticeText?: string
  questions?: { id: string; text: string }[]
}

interface RawSurveyCurrent {
  round?: RawSurveyRound | null
  roundId?: string | null
  opensAt?: string | null
  closesAt?: string | null
  templateVersion?: number
  noticeText?: string
  questions?: { id: string; text: string }[]
  answered?: boolean
  draft?: boolean
  answers?: { questionId: string; value: number }[]
}

/**
 * Приводит ответ `GET /surveys/current` к одному виду: открытый раунд приходит либо конвертом `round`,
 * либо плоскими полями (контракт M5 фиксировал оба варианта).
 */
export function normalizeSurveyCurrent(raw: RawSurveyCurrent | null | undefined): SurveyCurrentDto | null {
  if (!raw) return null
  const round = raw.round ?? null
  const roundId = raw.roundId ?? round?.id ?? null
  if (!roundId) return null
  return {
    roundId,
    opensAt: raw.opensAt ?? round?.opensAt ?? null,
    closesAt: raw.closesAt ?? round?.closesAt ?? null,
    templateVersion: raw.templateVersion ?? round?.templateVersion,
    noticeText: raw.noticeText ?? round?.noticeText ?? '',
    questions: raw.questions ?? round?.questions ?? [],
    answered: Boolean(raw.answered),
    draft: Boolean(raw.draft),
    answers: raw.answers ?? [],
  }
}

export function useCurrentSurvey(enabled = true) {
  return useQuery({
    queryKey: ['surveys', 'current'],
    queryFn: () => request<RawSurveyCurrent | null>('/surveys/current').then(normalizeSurveyCurrent),
    enabled,
    retry: false,
  })
}

export function useSubmitSurvey(roundId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: SurveySubmitInput) =>
      request<SurveySubmitResultDto>(`/surveys/${roundId}/answers`, { method: 'POST', body: input }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.surveys }),
  })
}

interface RawSurveyResults {
  roundId?: string | null
  opensAt?: string | null
  groupBy?: string
  minGroupSize?: number
  groups?: SurveyGroupDto[]
  hidden?: SurveyHiddenGroupDto[]
}

function normalizeSurveyResults(raw: RawSurveyResults | null | undefined): SurveyResultsDto {
  return {
    roundId: raw?.roundId ?? null,
    opensAt: raw?.opensAt ?? null,
    groupBy: raw?.groupBy,
    minGroupSize: raw?.minGroupSize,
    groups: raw?.groups ?? [],
    hidden: raw?.hidden ?? [],
  }
}

export function useSurveyResults(params: QueryParams = {}, enabled = true) {
  return useQuery({
    queryKey: keys.surveyResults(params),
    queryFn: () => request<RawSurveyResults>(`/surveys/results${toQuery(params)}`).then(normalizeSurveyResults),
    enabled,
    retry: false,
  })
}

export function useSurveyTemplate(enabled = true) {
  return useQuery({
    queryKey: keys.surveyTemplate,
    queryFn: () => request<SurveyTemplateDto>('/surveys/template'),
    enabled,
    retry: false,
  })
}

export function useSaveSurveyTemplate() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: { questions: { id: string; text: string }[]; noticeText: string }) =>
      request<SurveyTemplateDto>('/surveys/template', { method: 'PUT', body }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.surveys }),
  })
}

export function useSurveySchedule(enabled = true) {
  return useQuery({
    queryKey: keys.surveySchedule,
    queryFn: () => request<SurveyScheduleDto>('/surveys/schedule'),
    enabled,
    retry: false,
  })
}

export function useSaveSurveySchedule() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: Partial<SurveyScheduleDto>) =>
      request<SurveyScheduleDto>('/surveys/schedule', { method: 'PUT', body }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.surveys }),
  })
}

/** Список встреч: бэкенд отдаёт массив, конверт `{items}` тоже принимаем. */
export function useOneOnOnes(params: QueryParams = {}) {
  return useQuery({
    queryKey: keys.oneOnOnes(params),
    queryFn: () =>
      request<PageResponse<OneOnOneDto> | OneOnOneDto[]>(`/one-on-ones${toQuery(params)}`).then(asPage),
    placeholderData: (previous) => previous,
  })
}

export function useCreateOneOnOne() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: { employeeId: string; scheduledAt: string; topic?: string }) =>
      request<OneOnOneDto>('/one-on-ones', { method: 'POST', body }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['one-on-ones'] }),
  })
}

export function useCompleteOneOnOne(id: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: { notes?: string }) =>
      request<OneOnOneDto>(`/one-on-ones/${id}/complete`, { method: 'POST', body }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['one-on-ones'] })
      queryClient.invalidateQueries({ queryKey: keys.queue })
    },
  })
}

export function useCancelOneOnOne(id: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: { comment?: string }) =>
      request<OneOnOneDto>(`/one-on-ones/${id}/cancel`, { method: 'POST', body }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['one-on-ones'] }),
  })
}

export function useUpdateOneOnOne(id: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: { topic?: string; scheduledAt?: string; notes?: string }) =>
      request<OneOnOneDto>(`/one-on-ones/${id}`, { method: 'PATCH', body }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['one-on-ones'] }),
  })
}

/* -------------------------------- Метрики -------------------------------- */

/** `GET /metrics/product` (D-101). Окно — `from`/`to`, пустые метрики приходят с `note`. */
export function useProductMetrics(params: QueryParams = {}, enabled = true) {
  return useQuery({
    queryKey: keys.metrics(params),
    queryFn: async (): Promise<{ from?: string | null; to?: string | null; metrics: MetricDto[] }> => {
      const payload = await request<MetricsResponse | MetricDto[]>(`/metrics/product${toQuery(params)}`)
      if (Array.isArray(payload)) return { metrics: payload }
      return { from: payload?.from, to: payload?.to, metrics: payload?.metrics ?? [] }
    },
    enabled,
    retry: false,
  })
}

/* ------------------------------- Настройки ------------------------------- */

export function useSettings(enabled = true) {
  return useQuery({
    queryKey: keys.settings,
    queryFn: () => request<SettingsResponse>('/settings'),
    enabled,
    retry: false,
  })
}

export function useUpdateSetting() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ key, value }: { key: string; value: string | number | boolean }) =>
      request<SettingsResponse>(`/settings/${encodeURIComponent(key)}`, { method: 'PUT', body: { value } }),
    onSuccess: (data) => {
      queryClient.setQueryData(keys.settings, data)
      queryClient.invalidateQueries({ queryKey: keys.me })
    },
  })
}

export function useUpdateOrg() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: UpdateOrgInput) => request<OrgDto>('/org', { method: 'PATCH', body }),
    onSuccess: (data) => {
      queryClient.setQueryData(keys.org, data)
      queryClient.invalidateQueries({ queryKey: keys.me })
    },
  })
}

export function useHolidays(year: number | null, enabled = true) {
  return useQuery({
    queryKey: keys.holidays(year),
    queryFn: () => request<HolidayDto[]>(`/calendar/holidays${toQuery({ year })}`),
    enabled,
    retry: false,
  })
}

export function useAddHoliday() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: { date: string; name?: string }) =>
      request<HolidayDto>('/calendar/holidays', { method: 'POST', body }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['holidays'] }),
  })
}

export function useDeleteHoliday() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (id: string) => request<void>(`/calendar/holidays/${id}`, { method: 'DELETE' }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['holidays'] }),
  })
}

/** Прогресс пересчёта после смены порогов или алгоритма (`GET /risk/jobs/{jobId}`). */
export function useRiskJob(jobId: string | null) {
  return useQuery({
    queryKey: keys.riskJob(jobId ?? ''),
    queryFn: () => request<RecalcJobDto>(`/risk/jobs/${jobId}`),
    enabled: Boolean(jobId),
    retry: false,
    refetchInterval: (query) => {
      const status = query.state.data?.status
      return status === 'QUEUED' || status === 'RUNNING' ? 2000 : false
    },
  })
}

/* -------------------------------- Импорт --------------------------------- */

export function downloadImportTemplate(entity: string): Promise<void> {
  return downloadFile(`/imports/templates/${entity}`, `${entity}-template.csv`)
}

export function downloadImportReport(jobId: string): Promise<void> {
  return downloadFile(`/imports/${jobId}/report`, `import-${jobId}-errors.csv`)
}

interface RawDryRun {
  total?: number
  created?: number
  createdCount?: number
  createCount?: number
  updated?: number
  updatedCount?: number
  updateCount?: number
  skipped?: number
  skippedCount?: number
  skipCount?: number
  errorCount?: number
  errors?: { row?: number; line?: number; column?: string | null; field?: string | null; message?: string; reason?: string }[]
}

/** Пробный прогон: принимает разные имена счётчиков, чтобы клиент не зависел от сборки бэкенда. */
export function normalizeDryRun(raw: RawDryRun | null | undefined): ImportDryRunResult {
  const created = raw?.created ?? raw?.createdCount ?? raw?.createCount ?? 0
  const updated = raw?.updated ?? raw?.updatedCount ?? raw?.updateCount ?? 0
  const skipped = raw?.skipped ?? raw?.skippedCount ?? raw?.skipCount ?? 0
  const errors = (raw?.errors ?? []).map((error) => ({
    row: error.row ?? error.line ?? 0,
    column: error.column ?? error.field ?? null,
    message: error.message ?? error.reason ?? 'Строка не прошла проверку',
  }))
  return {
    total: raw?.total ?? created + updated + skipped + errors.length,
    created,
    updated,
    skipped,
    errors,
  }
}

export function useImportDryRun(entity: string) {
  return useMutation({
    mutationFn: (file: File) =>
      uploadFile<RawDryRun>(`/imports/${entity}/dry-run`, file).then(normalizeDryRun),
  })
}

export function useRunImport(entity: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (file: File) => uploadFile<ImportJobDto>(`/imports/${entity}`, file),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.imports }),
  })
}

export function useImportJob(jobId: string | null) {
  return useQuery({
    queryKey: keys.importJob(jobId ?? ''),
    queryFn: () => request<ImportJobDetailDto>(`/imports/${jobId}`),
    enabled: Boolean(jobId),
    retry: false,
    refetchInterval: (query) => {
      const status = query.state.data?.status
      return status === 'QUEUED' || status === 'RUNNING' ? 1500 : false
    },
  })
}

/* -------------------------------- Прочее -------------------------------- */

export function useAudit(params: QueryParams = {}, enabled = true) {
  return useQuery({
    queryKey: keys.audit(params),
    queryFn: () =>
      request<PageResponse<AuditEntryDto> | AuditEntryDto[]>(`/audit${toQuery(params)}`).then(asPage),
    enabled,
    placeholderData: (previous) => previous,
  })
}

/** История импортов: массив или конверт `{items}`. */
export function useImports(enabled = true) {
  return useQuery({
    queryKey: keys.imports,
    queryFn: () =>
      request<PageResponse<ImportJobDto> | ImportJobDto[]>('/imports').then(asPage),
    enabled,
    retry: false,
  })
}

export function useRefreshMe() {
  const queryClient = useQueryClient()
  return () => queryClient.invalidateQueries({ queryKey: ['me'] })
}

export type { MeResponse }
