import { Route, Routes } from 'react-router-dom'
import { AppLayout } from './AppLayout'
import { RequireAuth, RequirePermission, RequirePermissionChild, ForbiddenPage } from './guards'
import { LoginPage } from '@/features/identity/pages/LoginPage'
import { SetupPage } from '@/features/identity/pages/SetupPage'
import { ActivatePage } from '@/features/identity/pages/ActivatePage'
import { QueuePage } from '@/features/queue/QueuePage'
import { NotFoundPage } from '@/features/errors/ErrorPages'
import { PeoplePage } from '@/features/people/PeoplePage'
import { EmployeeCardPage } from '@/features/people/EmployeeCardPage'
import { ProjectsPage } from '@/features/projects/ProjectsPage'
import { BoardPage } from '@/features/projects/BoardPage'
import { TaskDrawer } from '@/features/projects/TaskDrawer'
import { TimelinePage } from '@/features/projects/TimelinePage'
import { MyTasksPage } from '@/features/projects/MyTasksPage'
import { TimePage } from '@/features/time/TimePage'
import { RatingsPage } from '@/features/ratings/RatingsPage'
import { UsersPage } from '@/features/users/UsersPage'
import { ProfilePage } from '@/features/profile/ProfilePage'
import { ActionNewPage } from '@/features/actions/ActionNewPage'
import { ActionsPage } from '@/features/actions/ActionsPage'
import { ActionDetailPage } from '@/features/actions/ActionDetailPage'
import { RiskRadarPage } from '@/features/risk/RiskRadarPage'
import { RiskSimulatePage } from '@/features/risk/RiskSimulatePage'
import { BudgetPage } from '@/features/budget/BudgetPage'
import { OutcomesPage } from '@/features/outcomes/OutcomesPage'
import { SurveysPage } from '@/features/surveys/SurveysPage'
import { SurveyFillPage } from '@/features/surveys/SurveyFillPage'
import { OneOnOnesPage } from '@/features/oneonone/OneOnOnesPage'
import { MetricsPage } from '@/features/metrics/MetricsPage'
import { ProductMetricsPage } from '@/features/metrics/ProductMetricsPage'
import { MyDataPage } from '@/features/me/MyDataPage'
import { MyRewardsPage } from '@/features/me/MyRewardsPage'
import { SettingsPage } from '@/features/system/SettingsPage'
import { ModelPage } from '@/features/system/ModelPage'
import { ImportPage } from '@/features/system/ImportPage'
import { AuditPage } from '@/features/system/AuditPage'
import { SystemLayout, SystemIndex } from '@/features/system/SystemLayout'

export function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/setup" element={<SetupPage />} />
      <Route path="/activate/:token" element={<ActivatePage />} />

      <Route element={<RequireAuth />}>
        <Route element={<AppLayout />}>
          <Route index element={<QueuePage />} />

          <Route element={<RequirePermission permission="employee.read" />}>
            <Route path="people" element={<PeoplePage />} />
            <Route path="people/:id" element={<EmployeeCardPage />} />
          </Route>

          <Route element={<RequirePermission permission="risk.read" />}>
            <Route path="risk" element={<RiskRadarPage />} />
            <Route path="risk/simulate" element={<RiskSimulatePage />} />
          </Route>

          <Route element={<RequirePermission permission="action.read" />}>
            <Route path="actions" element={<ActionsPage />} />
            <Route path="actions/:id" element={<ActionDetailPage />} />
            <Route path="me/rewards" element={<MyRewardsPage />} />
          </Route>

          <Route element={<RequirePermission permission="action.propose" />}>
            <Route path="actions/new" element={<ActionNewPage />} />
          </Route>

          <Route element={<RequirePermission permission="project.read" />}>
            <Route path="projects" element={<ProjectsPage />} />
            <Route path="projects/:id" element={<BoardPage />}>
              <Route path="tasks/:tid" element={<TaskDrawer />} />
            </Route>
            <Route path="projects/:id/timeline" element={<TimelinePage />} />
          </Route>

          <Route element={<RequirePermission permission="task.read" />}>
            <Route path="me/tasks" element={<MyTasksPage />} />
          </Route>

          <Route element={<RequirePermission permission="timeentry.write" />}>
            <Route path="time" element={<TimePage />} />
          </Route>

          <Route element={<RequirePermission permission="rating.write" />}>
            <Route path="ratings" element={<RatingsPage />} />
          </Route>

          <Route element={<RequirePermission anyOf={['survey.take', 'survey.manage', 'survey.results.read']} />}>
            <Route path="surveys" element={<SurveysPage />} />
            <Route path="surveys/:roundId" element={<SurveyFillPage />} />
          </Route>

          <Route element={<RequirePermission permission="oneonone.read" />}>
            <Route path="one-on-ones" element={<OneOnOnesPage />} />
          </Route>

          <Route element={<RequirePermission permission="metrics.read" />}>
            <Route path="metrics" element={<MetricsPage />} />
            <Route path="metrics/product" element={<ProductMetricsPage />} />
            <Route path="metrics/outcomes" element={<OutcomesPage />} />
          </Route>

          <Route
            element={
              <RequirePermission
                anyOf={['org.settings.manage', 'user.manage', 'audit.read', 'import.run', 'budget.read']}
              />
            }
          >
            <Route path="system" element={<SystemLayout />}>
              <Route index element={<SystemIndex />} />
              <Route
                path="settings"
                element={
                  <RequirePermissionChild permission="org.settings.manage">
                    <SettingsPage />
                  </RequirePermissionChild>
                }
              />
              <Route
                path="model"
                element={
                  <RequirePermissionChild permission="model.select">
                    <ModelPage />
                  </RequirePermissionChild>
                }
              />
              <Route
                path="budget"
                element={
                  <RequirePermissionChild permission="budget.read">
                    <BudgetPage />
                  </RequirePermissionChild>
                }
              />
              <Route
                path="users"
                element={
                  <RequirePermissionChild permission="user.manage">
                    <UsersPage />
                  </RequirePermissionChild>
                }
              />
              <Route
                path="import"
                element={
                  <RequirePermissionChild permission="import.run">
                    <ImportPage />
                  </RequirePermissionChild>
                }
              />
              <Route
                path="audit"
                element={
                  <RequirePermissionChild permission="audit.read">
                    <AuditPage />
                  </RequirePermissionChild>
                }
              />
            </Route>
          </Route>

          <Route path="profile" element={<ProfilePage />} />
          <Route path="me/data" element={<MyDataPage />} />
          <Route path="forbidden" element={<ForbiddenPage />} />
          <Route path="*" element={<NotFoundPage />} />
        </Route>
      </Route>

      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  )
}
