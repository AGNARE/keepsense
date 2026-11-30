import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { request } from '@/api/client'
import type {
  AuditEntryDto,
  BoardResponse,
  EmployeeDto,
  HomeQueueResponse,
  HrActionDto,
  ImportJobDto,
  MeResponse,
  ModelCard,
  NotificationDto,
  OneOnOneDto,
  PageResponse,
  ProjectDto,
  RecommendationView,
  RiskSnapshotView,
  SignalSnapshotView,
  SurveyRoundDto,
  TaskDto,
} from '@/api/types'

/** Ключи кеша в одном месте — чтобы инвалидация была предсказуемой. */
export const keys = {
  me: ['me'] as const,
  queue: ['home', 'queue'] as const,
  employees: (params: Record<string, unknown>) => ['employees', params] as const,
  employee: (id: string) => ['employees', id] as const,
  risk: (params: Record<string, unknown>) => ['risk', params] as const,
  riskCard: (id: string) => ['risk', id] as const,
  recommendations: ['recommendations'] as const,
  actions: (params: Record<string, unknown>) => ['actions', params] as const,
  action: (id: string) => ['actions', id] as const,
  projects: ['projects'] as const,
  board: (id: string, params: Record<string, unknown>) => ['projects', id, 'board', params] as const,
  task: (id: string) => ['tasks', id] as const,
  myTasks: ['me', 'tasks'] as const,
  notifications: ['notifications'] as const,
  models: ['models'] as const,
  surveys: ['surveys'] as const,
  oneOnOnes: (params: Record<string, unknown>) => ['one-on-ones', params] as const,
  audit: (params: Record<string, unknown>) => ['audit', params] as const,
  imports: ['imports'] as const,
}

function toQuery(params: Record<string, unknown>): string {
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

/* ------------------------------ Сотрудники ------------------------------ */

export function useEmployees(params: Record<string, unknown> = {}) {
  return useQuery({
    queryKey: keys.employees(params),
    queryFn: () => request<PageResponse<EmployeeDto>>(`/employees${toQuery(params)}`),
  })
}

export function useEmployee(id: string | undefined) {
  return useQuery({
    queryKey: keys.employee(id ?? ''),
    queryFn: () => request<EmployeeDto>(`/employees/${id}`),
    enabled: Boolean(id),
  })
}

export function useSignals(employeeId: string | undefined) {
  return useQuery({
    queryKey: ['signals', employeeId],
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

/* --------------------------------- Риск --------------------------------- */

export function useRisk(params: Record<string, unknown> = {}) {
  return useQuery({
    queryKey: keys.risk(params),
    queryFn: () => request<PageResponse<RiskSnapshotView>>(`/risk${toQuery(params)}`),
  })
}

export function useRiskCard(employeeId: string | undefined) {
  return useQuery({
    queryKey: keys.riskCard(employeeId ?? ''),
    queryFn: () => request<RiskSnapshotView & { history?: RiskSnapshotView[] }>(`/risk/${employeeId}`),
    enabled: Boolean(employeeId),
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

export function useSimulateRisk() {
  return useMutation({
    mutationFn: (body: { employeeId: string; features: Record<string, number> }) =>
      request<{ probability: number; score: number; level: string }>('/risk/simulate', { method: 'POST', body }),
  })
}

/* ------------------------------- Действия ------------------------------- */

export function useActions(params: Record<string, unknown> = {}) {
  return useQuery({
    queryKey: keys.actions(params),
    queryFn: () => request<PageResponse<HrActionDto>>(`/actions${toQuery(params)}`),
  })
}

export function useAction(id: string | undefined) {
  return useQuery({
    queryKey: keys.action(id ?? ''),
    queryFn: () => request<HrActionDto & { events?: unknown[] }>(`/actions/${id}`),
    enabled: Boolean(id),
  })
}

export function useActionTransition(id: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ transition, body }: { transition: string; body?: Record<string, unknown> }) =>
      request<HrActionDto>(`/actions/${id}/${transition}`, { method: 'POST', body: body ?? {} }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['actions'] })
      queryClient.invalidateQueries({ queryKey: keys.action(id) })
      queryClient.invalidateQueries({ queryKey: keys.me })
      queryClient.invalidateQueries({ queryKey: keys.queue })
    },
  })
}

export function useCreateAction() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: Record<string, unknown>) =>
      request<HrActionDto>('/actions', { method: 'POST', body }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['actions'] })
      queryClient.invalidateQueries({ queryKey: keys.queue })
    },
  })
}

/* ------------------------------- Проекты -------------------------------- */

export function useProjects() {
  return useQuery({ queryKey: keys.projects, queryFn: () => request<ProjectDto[]>('/projects') })
}

export function useBoard(projectId: string | undefined, params: Record<string, unknown> = {}) {
  return useQuery({
    queryKey: keys.board(projectId ?? '', params),
    queryFn: () => request<BoardResponse>(`/projects/${projectId}/board${toQuery(params)}`),
    enabled: Boolean(projectId),
  })
}

export function useTask(taskId: string | undefined) {
  return useQuery({
    queryKey: keys.task(taskId ?? ''),
    queryFn: () => request<TaskDto & { events?: unknown[] }>(`/tasks/${taskId}`),
    enabled: Boolean(taskId),
  })
}

export function useMyTasks() {
  return useQuery({ queryKey: keys.myTasks, queryFn: () => request<TaskDto[]>('/me/tasks') })
}

export function useUpdateTaskStatus() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ taskId, status, version }: { taskId: string; status: string; version: number }) =>
      request<TaskDto>(`/tasks/${taskId}/status`, { method: 'POST', body: { status, version } }),
    onSuccess: (task) => {
      queryClient.invalidateQueries({ queryKey: ['projects'] })
      queryClient.invalidateQueries({ queryKey: keys.task(task.id) })
      queryClient.invalidateQueries({ queryKey: keys.myTasks })
    },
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

export function useNotifications() {
  return useQuery({
    queryKey: keys.notifications,
    queryFn: () => request<NotificationDto[]>('/notifications'),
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

export function useCurrentSurvey() {
  return useQuery({
    queryKey: ['surveys', 'current'],
    queryFn: () => request<SurveyRoundDto | null>('/surveys/current'),
    retry: false,
  })
}

export function useOneOnOnes(params: Record<string, unknown> = {}) {
  return useQuery({
    queryKey: keys.oneOnOnes(params),
    queryFn: () => request<PageResponse<OneOnOneDto>>(`/one-on-ones${toQuery(params)}`),
  })
}

/* -------------------------------- Прочее -------------------------------- */

export function useAudit(params: Record<string, unknown> = {}) {
  return useQuery({
    queryKey: keys.audit(params),
    queryFn: () => request<PageResponse<AuditEntryDto>>(`/audit${toQuery(params)}`),
  })
}

export function useImports() {
  return useQuery({ queryKey: keys.imports, queryFn: () => request<ImportJobDto[]>('/imports') })
}

export function useRefreshMe() {
  const queryClient = useQueryClient()
  return () => queryClient.invalidateQueries({ queryKey: ['me'] })
}

export type { MeResponse }
