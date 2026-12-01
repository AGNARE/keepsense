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
  title?: string
  text: string
  suggestedActions: string[]
  suggestedRewardLevel?: 'S' | 'M' | 'L'
  kpi?: number | null
  riskScore?: number | null
  riskLevel?: 'LOW' | 'MEDIUM' | 'HIGH' | 'NONE'
  computedAt: string
}

/** Карточка риска (раздел 8.5): снимок и история. */
export type RiskLevel = 'LOW' | 'MEDIUM' | 'HIGH' | 'NONE'
export type RiskSource = 'ML' | 'FALLBACK'

export interface RiskView {
  employeeId: string
  snapshotId?: string
  computedAt: string
  score: number | null
  level: RiskLevel
  features: Record<string, number>
  measured?: Record<string, boolean>
  factors: RiskFactor[]
  coverage: number
  algorithm: string
  modelVersion?: string | null
  dataOrigin?: string | null
  source: RiskSource
  trigger?: string | null
  trend30?: number | null
}

export interface RiskCardResponse {
  snapshot: RiskView
  history: RiskView[]
}

/** Ответ `POST /risk/simulate`: балл считается на сервере, снимок не сохраняется (FR-RSK-9). */
export interface SimulateResponse {
  probability: number
  score: number
  level: RiskLevel
  factors: RiskFactor[]
  source?: RiskSource
}

/** Стоимость под риском (5.11) — только при `salary.read`. */
export interface RiskCostResponse {
  amount: string
  currency: string
  note?: string
}

/** Строка радара рисков (UX-HR-2, раздел 8.5). */
export interface RadarRow {
  employeeId: string
  employeeName: string
  departmentName?: string | null
  position?: string | null
  score: number | null
  level: RiskLevel
  trend30?: number | null
  topFactor?: string | null
  coverage: number
  recommendationSegment?: string | null
  recommendationText?: string | null
  hasActiveAction: boolean
  source: RiskSource
  computedAt: string
}

export interface RiskRadarTotals {
  high: number
  medium: number
  low: number
  none: number
  total: number
  costUnderRisk?: string
}

export interface RiskRadarResponse {
  rows: PageResponse<RadarRow>
  totals: RiskRadarTotals
}

/* -------------------------------- Действия ------------------------------- */

export type ActionStatus = 'PROPOSED' | 'APPROVED' | 'REJECTED' | 'CANCELLED' | 'DONE'
export type ActionType = 'RETENTION_MEASURE' | 'BONUS'
export type ActionOutcome = 'EFFECTIVE' | 'PARTIAL' | 'NOT_EFFECTIVE' | 'UNKNOWN'
export type RewardLevel = 'S' | 'M' | 'L'

/** Основание-снимок действия (FR-ACT-2): фиксируется сервером на момент создания. */
export interface ActionBasis {
  createdAt?: string
  snapshotId?: string
  riskScore?: number | null
  riskLevel?: RiskLevel | null
  coverage?: number | null
  algorithm?: string | null
  computedAt?: string | null
  kpi?: number | null
  kpiPeriod?: string | null
  departmentId?: string | null
  managerId?: string | null
  rewardPercent?: number | null
  rewardCap?: number | null
  retentionMultiplier?: number | null
  segment?: string | null
}

export interface HrActionDto {
  id: string
  employeeId: string
  employeeName?: string | null
  type: ActionType
  measureTypeCode?: string | null
  measureTypeTitle?: string | null
  title: string
  description: string
  proposedBy?: string | null
  proposedByName?: string | null
  responsibleId?: string | null
  responsibleName?: string | null
  dueDate?: string | null
  rewardLevel?: RewardLevel | null
  amount?: string | null
  currency?: string | null
  status: ActionStatus
  decidedBy?: string | null
  decidedByName?: string | null
  decidedAt?: string | null
  decisionComment?: string | null
  outcome?: ActionOutcome | null
  outcomeComment?: string | null
  doneAt?: string | null
  overBudget?: boolean
  selfApproved?: boolean
  basis?: ActionBasis | null
  budgetId?: string | null
  createdAt: string
  updatedAt?: string | null
  overdue?: boolean
}

export interface ActionEventDto {
  id?: string
  type: string
  typeTitle?: string | null
  actorId?: string | null
  actorName?: string | null
  fromStatus?: ActionStatus | null
  toStatus?: ActionStatus | null
  payload?: unknown
  at: string
}

export interface ActionDetailResponse {
  action: HrActionDto
  events: ActionEventDto[]
}

export interface ActionTypeDto {
  id?: string
  code: string
  title: string
  active?: boolean
  sort?: number
}

export interface CreateActionInput {
  employeeId: string
  type: ActionType
  measureTypeCode?: string
  title: string
  description: string
  responsibleId?: string
  dueDate?: string
  rewardLevel?: RewardLevel
  force?: boolean
  forceReason?: string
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

export type OneOnOneStatus = 'PLANNED' | 'COMPLETED' | 'CANCELLED' | 'MISSED'

export interface OneOnOneDto {
  id: string
  employeeId: string
  employeeName?: string
  organizerId: string
  organizerName?: string
  scheduledAt: string
  topic?: string
  status: OneOnOneStatus
  /** Заметки отдаются только автору встречи (FR-1ON1-4). */
  notes?: string
  completedAt?: string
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
  departmentId?: string | null
  departmentName?: string | null
  periodStart: string
  periodEnd: string
  /** Лимит бюджета: сервер отдаёт поле `limit`, деньги — строкой. */
  limit: string
  currency: string
  reserved: string
  spent: string
  remaining: string
  overBudget?: boolean
}

export interface BudgetInput {
  departmentId?: string | null
  periodStart: string
  periodEnd: string
  amount: string
  currency?: string
}

/* ---------------------------- Результаты мер ----------------------------- */

export interface OutcomeTypeStat {
  type: string
  typeTitle?: string | null
  measureTypeCode?: string | null
  measureTypeTitle?: string | null
  total: number
  done: number
  effective: number
  partial: number
  notEffective: number
  unknown: number
  /** Доля `EFFECTIVE` среди выполненных, 0..1. */
  effectiveRate: number
  avgRiskDelta30?: number | null
  avgRiskDelta60?: number | null
  avgRiskDelta90?: number | null
  overBudget: number
  cost?: string | null
}

export interface OutcomeCosts {
  limit: string
  reserved: string
  spent: string
  remaining: string
  currency: string
}

export interface OutcomeGroup {
  group: string
  title?: string | null
  size: number
  retention6m?: number | null
  retention12m?: number | null
}

export interface OutcomeModelQuality {
  exits: number
  exitsWithHigh90d: number
  highBeforeExitRate?: number | null
  actionsWithFollowup: number
  avgRiskDelta90?: number | null
}

/** `GET /outcomes/summary` (FR-OUT-3): блоки рисуются по фактическому ответу. */
export interface OutcomeSummaryDto {
  periodMonths: number
  generatedAt?: string
  byType?: OutcomeTypeStat[]
  costs?: OutcomeCosts | null
  comparison?: OutcomeGroup[]
  modelQuality?: OutcomeModelQuality | null
  disclaimer?: string | null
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

/* -------------------------------- Опросы --------------------------------- */

export type SurveyFrequency = 'WEEKLY' | 'BIWEEKLY' | 'MONTHLY'
export type SurveyGroupBy = 'org' | 'department' | 'team'

export interface SurveyQuestionDto {
  id: string
  text: string
}

export interface SurveyAnswerDto {
  questionId: string
  value: number
}

/**
 * `GET /surveys/current`. Контракт отдаёт открытый раунд конвертом (`round`) либо плоскими полями —
 * хук нормализует оба варианта, чтобы клиент не зависел от сборки бэкенда.
 */
export interface SurveyCurrentDto {
  roundId: string
  opensAt?: string | null
  closesAt?: string | null
  templateVersion?: number
  noticeText: string
  questions: SurveyQuestionDto[]
  answered: boolean
  draft?: boolean
  answers: SurveyAnswerDto[]
}

export interface SurveySubmitInput {
  answers: SurveyAnswerDto[]
  draft?: boolean
}

export interface SurveySubmitResultDto {
  answered: boolean
  draft: boolean
  submittedAt?: string
}

export interface SurveyQuestionAverageDto {
  questionId: string
  text?: string | null
  average: number | null
}

export interface SurveyRoundPointDto {
  roundId?: string
  opensAt?: string | null
  averageIndex: number | null
}

export interface SurveyGroupDto {
  id?: string
  name: string
  respondents: number
  invited: number
  /** Доля ответивших 0..1. */
  responseRate: number | null
  /** Средний индекс по шкале 1–5. */
  averageIndex: number | null
  questions?: SurveyQuestionAverageDto[]
  dynamics?: SurveyRoundPointDto[]
}

export interface SurveyHiddenGroupDto {
  name: string
  reason: string
}

export interface SurveyResultsDto {
  roundId?: string | null
  opensAt?: string | null
  groupBy?: string
  minGroupSize?: number
  groups: SurveyGroupDto[]
  hidden: SurveyHiddenGroupDto[]
}

export interface SurveyTemplateDto {
  version: number
  noticeText: string
  questions: SurveyQuestionDto[]
}

export interface SurveyScheduleDto {
  frequency: SurveyFrequency
  /** 1 — понедельник … 7 — воскресенье. */
  weekday: number
  windowDays: number
  enabled: boolean
}

/* ------------------------------ Настройки -------------------------------- */

export interface RiskSettingsView {
  lowThreshold: number
  highThreshold: number
  minCoverage: number
  algorithm: string
}

export interface KpiSettingsView {
  weightTime: number
  weightReopen: number
  weightRating: number
}

export interface RecoSettingsView {
  kpiHigh: number
  kpiMid: number
}

/** Доли и суммы сервер отдаёт строкой (`BigDecimal`), чтобы не терять точность. */
export interface RewardsSettingsView {
  levelSPct: string | number
  levelMPct: string | number
  levelLPct: string | number
  maxBonusPct: string | number
  retentionMultiplier: string | number
  hrApprovalLimit: string | number
}

export interface ActionsSettingsView {
  slaReminderHours: number
  slaEscalationBusinessDays: number
}

export interface SurveysSettingsView {
  minGroupSize: number
}

export interface SettingsResponse {
  /** Плоская карта `ключ → значение`; значения — скаляры (`string`/`number`/`boolean`). */
  values: Record<string, unknown>
  risk: RiskSettingsView
  kpi: KpiSettingsView
  reco: RecoSettingsView
  rewards: RewardsSettingsView
  actions: ActionsSettingsView
  surveys: SurveysSettingsView
}

export interface UpdateOrgInput {
  name: string
  currency: string
  timezone: string
  workDaysMask?: number
  workHoursPerDay?: number
}

export interface HolidayDto {
  id: string
  date: string
  name?: string | null
}

/* -------------------------------- Метрики -------------------------------- */

/** Метрика D-101: `value` — число, доля или карта; `note` объясняет пустое значение. */
export interface MetricDto {
  id: string
  title: string
  value: unknown
  unit?: string | null
  details?: Record<string, unknown> | null
  note?: string | null
}

export interface MetricsResponse {
  from?: string | null
  to?: string | null
  metrics: MetricDto[]
}

/* --------------------------------- Импорт -------------------------------- */

export type ImportStatus = 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED'

export interface ImportRowError {
  row: number
  column?: string | null
  message: string
}

/** Нормализованный пробный прогон: «создать / обновить / пропустить / ошибки». */
export interface ImportDryRunResult {
  total: number
  created: number
  updated: number
  skipped: number
  errors: ImportRowError[]
}

export interface ImportJobDetailDto extends ImportJobDto {
  errors?: ImportRowError[]
}

/** Прогресс массового пересчёта риска (`GET /risk/jobs/{jobId}`). */
export interface RecalcJobDto {
  id: string
  status: ImportStatus
  total: number
  processed: number
  failed: number
  createdAt?: string | null
  finishedAt?: string | null
}
