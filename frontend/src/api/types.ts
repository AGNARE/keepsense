/** Типы API KeepSense. Форма соответствует контрактам раздела 8 ТЗ и DTO бэкенда. */

export type Role = 'OWNER' | 'HR' | 'MANAGER' | 'EMPLOYEE'
export type Scope = 'ALL' | 'TEAM' | 'SELF'

export interface MeResponse {
  user: { id: string; fullName: string; role: Role; employeeId: string; email: string }
  organization: { name: string; currency: string; timezone: string }
  permissions: { code: string; scope: Scope }[]
  features: { demo: boolean; mailEnabled: boolean }
  queueCounts: Record<string, number>
}

export interface PageResponse<T> {
  items: T[]
  page: number
  size: number
  total: number
}

export interface ProblemDetail {
  type?: string
  title?: string
  status?: number
  detail?: string
  code?: string
  requestId?: string
  errors?: { field: string; code: string; message: string }[]
}

/* ------------------------------- Организация ------------------------------ */

export interface DepartmentDto {
  id: string
  name: string
  parentId?: string | null
}

export interface OrgDto {
  name: string
  currency: string
  timezone: string
  workDaysMask: number
  workHoursPerDay: number
}

export type EmployeeStatus = 'ACTIVE' | 'ON_LEAVE' | 'LEFT'
export type Grade = 'JUNIOR' | 'MIDDLE' | 'SENIOR' | 'LEAD'

export interface EmployeeDto {
  id: string
  fullName: string
  email?: string
  departmentId?: string
  departmentName?: string
  position?: string
  grade: Grade
  managerId?: string
  managerName?: string
  hireDate?: string
  salary?: string | null
  status: EmployeeStatus
  tenureMonths: number
}

export interface EmployeeListParams {
  query?: string
  departmentId?: string
  grade?: string
  status?: string
  page?: number
  size?: number
  sort?: string
}

/* ---------------------------------- Риск --------------------------------- */

export interface RiskFactor {
  feature: string
  value: number
  baseline: number
  contributionPp: number
  direction: 'UP' | 'DOWN'
}

export interface RiskSnapshotView {
  employeeId: string
  score: number | null
  level: 'LOW' | 'MEDIUM' | 'HIGH' | 'NONE'
  coverage: number
  algorithm: string
  modelVersion?: string
  source: 'ML' | 'FALLBACK'
  computedAt: string
  features: Record<string, number>
  measured: Record<string, boolean>
  factors: RiskFactor[]
}

export interface SignalSnapshotView {
  employeeId: string
  computedAt: string
  features: Record<string, number>
  measured: Record<string, boolean>
  coverage: number
  featureSchemaVersion?: number
}

export interface RecommendationView {
  employeeId: string
  segment: string
  text: string
  suggestedActions: string[]
  kpi?: number | null
  computedAt: string
}

/* -------------------------------- Действия ------------------------------- */

export type ActionStatus = 'PROPOSED' | 'APPROVED' | 'REJECTED' | 'CANCELLED' | 'DONE'

export interface HrActionDto {
  id: string
  employeeId: string
  employeeName?: string
  type: 'RETENTION_MEASURE' | 'BONUS'
  title: string
  description: string
  status: ActionStatus
  rewardLevel?: 'S' | 'M' | 'L'
  amount?: string
  currency?: string
  dueDate?: string
  proposedByName?: string
  decidedByName?: string
  outcome?: 'EFFECTIVE' | 'PARTIAL' | 'NOT_EFFECTIVE' | 'UNKNOWN'
  overBudget?: boolean
  selfApproved?: boolean
  createdAt: string
}

/* -------------------------------- Очередь -------------------------------- */

export interface QueueItem {
  kind: string
  title: string
  subtitle?: string
  to: string
  badge?: { label: string; tone: string }
  meta?: string
}

export interface QueueBlock {
  id: string
  title: string
  hint?: string
  count: number
  items: QueueItem[]
  allTo?: string
}

export interface HomeQueueResponse {
  role: Role
  blocks: QueueBlock[]
  kpis?: { label: string; value: string; hint?: string; tone?: string }[]
}

/* -------------------------------- Проекты -------------------------------- */

export type ProjectStatus = 'ACTIVE' | 'ARCHIVED'
export type TaskStatus = 'TODO' | 'IN_PROGRESS' | 'REVIEW' | 'DONE'
export type TaskPriority = 'LOW' | 'NORMAL' | 'HIGH' | 'CRITICAL'

export interface ProjectMemberDto {
  employeeId: string
  fullName: string
}

export interface ProjectDto {
  id: string
  name: string
  description?: string
  ownerId?: string
  ownerName?: string
  plannedStart?: string
  plannedEnd?: string
  status: ProjectStatus
  members?: ProjectMemberDto[]
  totalTasks?: number
  openTasks?: number
  createdAt?: string
  updatedAt?: string
  version?: number
}

export interface TaskDto {
  id: string
  projectId: string
  projectName?: string
  title: string
  description?: string
  assigneeId?: string
  assigneeName?: string
  priority: TaskPriority
  estimateHours?: number
  plannedStart?: string
  dueDate?: string
  status: TaskStatus
  reopenCount: number
  completedAt?: string
  archivedAt?: string
  overdue?: boolean
  createdAt?: string
  updatedAt?: string
  version: number
}

export interface TaskEventDto {
  id: string
  type: string
  fromValue?: string
  toValue?: string
  actorId?: string
  actorName?: string
  at: string
}

export interface TaskDetailResponse {
  task: TaskDto
  history: TaskEventDto[]
}

export interface BoardColumnDto {
  status: TaskStatus
  count: number
  tasks: TaskDto[]
}

export interface BoardResponse {
  project: ProjectDto
  columns: BoardColumnDto[]
  total: number
}

export interface TimelineBarDto {
  id: string
  title: string
  status: TaskStatus
  priority: TaskPriority
  plannedStart?: string
  dueDate?: string
  overdue: boolean
}

export interface TimelineGroupDto {
  assigneeId?: string
  assigneeName?: string
  tasks: TimelineBarDto[]
}

export interface TimelineResponse {
  project: ProjectDto
  from?: string
  to?: string
  groups: TimelineGroupDto[]
}

export interface CreateProjectInput {
  name: string
  description?: string
  ownerId?: string
  memberIds?: string[]
  plannedStart?: string
  plannedEnd?: string
}

export interface CreateTaskInput {
  title: string
  description?: string
  assigneeId?: string
  priority?: TaskPriority
  estimateHours?: number
  plannedStart?: string
  dueDate?: string
}

export interface UpdateTaskInput {
  title?: string
  description?: string
  assigneeId?: string | null
  priority?: TaskPriority
  estimateHours?: number | null
  plannedStart?: string | null
  dueDate?: string | null
  version?: number
}

/* --------------------------------- Часы ---------------------------------- */

export type TimeEntrySource = 'MANUAL' | 'IMPORT' | 'TASK'
export type AbsenceType = 'VACATION' | 'SICK' | 'OTHER'

export interface TimeEntryDto {
  id: string
  employeeId: string
  employeeName?: string
  date: string
  hours: number
  source: TimeEntrySource
  taskId?: string
  taskTitle?: string
  createdAt?: string
  updatedAt?: string
  version?: number
}

export interface AbsenceDto {
  id: string
  employeeId: string
  employeeName?: string
  dateFrom: string
  dateTo: string
  type: AbsenceType
  createdAt?: string
  updatedAt?: string
  version?: number
}

export interface CreateTimeEntryInput {
  employeeId?: string
  date: string
  hours: number
  taskId?: string
  source?: TimeEntrySource
}

export interface UpdateTimeEntryInput {
  hours: number
  taskId?: string
  source?: TimeEntrySource
}

/** Сохранение часов: существующая запись обновляется, новая создаётся (FR-SIG-1). */
export interface SaveTimeEntryInput {
  entryId?: string
  employeeId?: string
  date: string
  hours: number
}

export interface CreateAbsenceInput {
  employeeId?: string
  dateFrom: string
  dateTo: string
  type: AbsenceType
}

/* --------------------------------- Оценки -------------------------------- */

export interface RatingDto {
  employeeId: string
  employeeName?: string
  period: string
  rating: number | null
  comment?: string
  updatedAt?: string
}

export interface RatingInput {
  employeeId: string
  rating: number | null
  comment?: string
}

export interface SaveRatingsInput {
  period: string
  items: RatingInput[]
}

/* ----------------------------- Пользователи ------------------------------ */

export type UserStatus = 'ACTIVE' | 'INVITED' | 'BLOCKED'

export interface UserDto {
  id: string
  employeeId?: string
  fullName: string
  email: string
  role: Role
  status: UserStatus
  lastLoginAt?: string | null
}

export interface InviteUserInput {
  fullName: string
  email: string
  role: Role
  managerId?: string
  departmentId?: string
  position?: string
  grade?: Grade
  salary?: number
  hireDate?: string
}

export interface InviteUserResponse {
  userId: string
  employeeId: string
  activationPath: string
}

export interface LinkResponse {
  path: string
}

/* -------------------------------- Прочее --------------------------------- */

export interface NotificationDto {
  id: string
  type: string
  title: string
  body?: string
  link?: string
  createdAt: string
  readAt?: string
}

export interface SurveyRoundDto {
  id: string
  opensAt: string
  closesAt: string
  questions: { id: string; text: string }[]
  noticeText: string
  answered: boolean
}

export interface OneOnOneDto {
  id: string
  employeeId: string
  employeeName?: string
  organizerId: string
  scheduledAt: string
  topic?: string
  status: 'PLANNED' | 'COMPLETED' | 'CANCELLED' | 'MISSED'
  notes?: string
  lateConfirmed?: boolean
}

export interface ModelCard {
  algorithm: string
  version: string
  trainedAt: string
  dataOrigin: string
  calibrated: boolean
  metrics: Record<string, number>
  descriptionRu: string
  active?: boolean
}

export interface BudgetDto {
  id: string
  departmentId?: string
  periodStart: string
  periodEnd: string
  amount: string
  currency: string
  reserved: string
  spent: string
  remaining: string
}

export interface ImportJobDto {
  id: string
  entity: string
  fileName: string
  status: 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED'
  total: number
  createdCount: number
  updatedCount: number
  skippedCount: number
  errorCount: number
  createdAt: string
  finishedAt?: string
}

export interface AuditEntryDto {
  id: string
  at: string
  actorId?: string
  actorName?: string
  eventType: string
  objectType?: string
  objectId?: string
  details?: Record<string, unknown>
  ip?: string
}
