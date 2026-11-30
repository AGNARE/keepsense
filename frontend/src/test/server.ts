import { setupServer } from 'msw/node'
import { http, HttpResponse } from 'msw'
import type { MeResponse } from '@/api/types'

/** Ответ `/me` по умолчанию: HR с полным набором прав. Тест может переопределить через server.use. */
export const hrMe: MeResponse = {
  user: { id: 'user-hr', fullName: 'Айгуль Осмонова', role: 'HR', employeeId: 'emp-hr', email: 'hr@keepsense.kg' },
  organization: { name: 'Тенгир Групп', currency: 'KGS', timezone: 'Asia/Bishkek' },
  permissions: [
    { code: 'employee.read', scope: 'ALL' },
    { code: 'employee.write', scope: 'ALL' },
    { code: 'salary.read', scope: 'ALL' },
    { code: 'risk.read', scope: 'ALL' },
    { code: 'reco.read', scope: 'ALL' },
    { code: 'action.read', scope: 'ALL' },
    { code: 'action.propose', scope: 'ALL' },
    { code: 'project.read', scope: 'ALL' },
    { code: 'project.manage', scope: 'ALL' },
    { code: 'task.read', scope: 'ALL' },
    { code: 'task.write', scope: 'ALL' },
    { code: 'timeentry.write', scope: 'ALL' },
    { code: 'absence.write', scope: 'ALL' },
    { code: 'user.manage', scope: 'ALL' },
    { code: 'import.run', scope: 'ALL' },
    { code: 'oneonone.read', scope: 'ALL' },
    { code: 'oneonone.manage', scope: 'ALL' },
    { code: 'survey.take', scope: 'SELF' },
  ],
  features: { demo: false, mailEnabled: false },
  queueCounts: { toDecide: 2, toApprove: 1, overdue: 0 },
}

export const managerMe: MeResponse = {
  ...hrMe,
  user: { id: 'user-mgr', fullName: 'Данияр Абдиев', role: 'MANAGER', employeeId: 'emp-mgr', email: 'mgr@keepsense.kg' },
  permissions: [
    { code: 'employee.read', scope: 'TEAM' },
    { code: 'risk.read', scope: 'TEAM' },
    { code: 'reco.read', scope: 'TEAM' },
    { code: 'action.read', scope: 'TEAM' },
    { code: 'action.propose', scope: 'TEAM' },
    { code: 'project.read', scope: 'ALL' },
    { code: 'project.manage', scope: 'ALL' },
    { code: 'task.read', scope: 'ALL' },
    { code: 'task.write', scope: 'ALL' },
    { code: 'timeentry.write', scope: 'TEAM' },
    { code: 'absence.write', scope: 'TEAM' },
    { code: 'rating.write', scope: 'TEAM' },
    { code: 'oneonone.read', scope: 'TEAM' },
    { code: 'oneonone.manage', scope: 'TEAM' },
    { code: 'survey.take', scope: 'SELF' },
  ],
  queueCounts: { teamAttention: 3, myProposals: 1, rating: 2 },
}

export const employeeMe: MeResponse = {
  ...hrMe,
  user: { id: 'user-emp', fullName: 'Нурлан Ким', role: 'EMPLOYEE', employeeId: 'emp-1', email: 'emp@keepsense.kg' },
  permissions: [
    { code: 'employee.read', scope: 'SELF' },
    { code: 'action.read', scope: 'SELF' },
    { code: 'project.read', scope: 'SELF' },
    { code: 'task.read', scope: 'SELF' },
    { code: 'task.write', scope: 'SELF' },
    { code: 'timeentry.write', scope: 'SELF' },
    { code: 'absence.write', scope: 'SELF' },
    { code: 'survey.take', scope: 'SELF' },
    { code: 'oneonone.read', scope: 'SELF' },
  ],
  queueCounts: { myTasks: 4 },
}

export const server = setupServer(
  http.get('/api/v1/me', () => HttpResponse.json(hrMe)),
)
