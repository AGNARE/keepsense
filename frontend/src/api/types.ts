/** Типы API KeepSense. Форма соответствует контрактам раздела 8 ТЗ. */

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

export interface EmployeeDto {
  id: string
  fullName: string
  email?: string
  departmentId?: string
  departmentName?: string
  position?: string
  grade: string
  managerId?: string
  managerName?: string
  hireDate?: string
  salary?: string
  status: string
  tenureMonths: number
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

export interface RiskFactor {
  feature: string
  value: number
  baseline: number
  contributionPp: number
  direction: 'UP' | 'DOWN'
}

export interface SignalSnapshotView {
  employeeId: string
  computedAt: string
  features: Record<string, number>
  measured: Record<string, boolean>
  coverage: number
}

export interface RecommendationView {
  employeeId: string
  segment: string
  text: string
  suggestedActions: string[]
  kpi?: number | null
  computedAt: string
}

export interface HrActionDto {
  id: string
  employeeId: string
  employeeName?: string
  type: 'RETENTION_MEASURE' | 'BONUS'
  title: string
  description: string
  status: 'PROPOSED' | 'APPROVED' | 'REJECTED' | 'CANCELLED' | 'DONE'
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

export interface TaskDto {
  id: string
  projectId: string
  title: string
  description?: string
  assigneeId?: string
  assigneeName?: string
  priority: 'LOW' | 'NORMAL' | 'HIGH' | 'CRITICAL'
  estimateHours?: number
  plannedStart?: string
  dueDate?: string
  status: 'TODO' | 'IN_PROGRESS' | 'REVIEW' | 'DONE'
  reopenCount: number
  archivedAt?: string
  version: number
}

export interface ProjectDto {
  id: string
  name: string
  description?: string
  ownerId?: string
  status: 'ACTIVE' | 'ARCHIVED'
  plannedStart?: string
  plannedEnd?: string
}

export interface BoardResponse {
  project: ProjectDto
  columns: Record<string, TaskDto[]>
  counts: Record<string, number>
}

export interface NotificationDto {
  id: string
  type: string
  title: string
  body?: string
  link?: string
  createdAt: string
  readAt?: string
}

export interface TimeEntryDto {
  id: string
  employeeId: string
  date: string
  hours: number
  source: string
  taskId?: string
}

export interface AbsenceDto {
  id: string
  employeeId: string
  dateFrom: string
  dateTo: string
  type: 'VACATION' | 'SICK' | 'OTHER'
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
