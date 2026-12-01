import { Link, Route, Routes } from 'react-router-dom'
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
import { SystemLayout, SystemIndex } from '@/features/system/SystemLayout'
import { Button, PageHeader } from '@/design/ui'

/** Заглушка для разделов, которые реализуются следующими этапами (M3–M6). */
function ComingSoon({ title, stage }: { title: string; stage: string }) {
  return (
    <div className="ks-col" style={{ gap: 16 }}>
      <PageHeader title={title} subtitle={`Раздел реализуется на этапе ${stage}.`} />
      <div className="ks-card" style={{ padding: 28, textAlign: 'center' }}>
        <p className="ks-sm ks-muted">Экран уже заведён в навигации и защищён правами — наполнение появится в следующем этапе.</p>
        <Link to="/" style={{ display: 'inline-block', marginTop: 16 }}>
          <Button variant="outline">Вернуться в «Мою очередь»</Button>
        </Link>
      </div>
    </div>
  )
}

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
            <Route path="surveys" element={<ComingSoon title="Опросы" stage="M5" />} />
            <Route path="surveys/:roundId" element={<ComingSoon title="Прохождение опроса" stage="M5" />} />
          </Route>

          <Route element={<RequirePermission permission="oneonone.read" />}>
            <Route path="one-on-ones" element={<ComingSoon title="Встречи 1:1" stage="M5" />} />
          </Route>

          <Route element={<RequirePermission permission="metrics.read" />}>
            <Route path="metrics" element={<ComingSoon title="Метрики" stage="M5" />} />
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
              <Route path="settings" element={<ComingSoon title="Настройки" stage="M6" />} />
              <Route path="model" element={<ComingSoon title="Модель" stage="M3" />} />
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
              <Route path="import" element={<ComingSoon title="Импорт" stage="M6" />} />
              <Route path="audit" element={<ComingSoon title="Журнал" stage="M5" />} />
            </Route>
          </Route>

          <Route path="profile" element={<ProfilePage />} />
          <Route path="me/data" element={<ComingSoon title="Мои данные и как они используются" stage="M5" />} />
          <Route path="me/rewards" element={<ComingSoon title="Мои поощрения" stage="M4" />} />
          <Route path="forbidden" element={<ForbiddenPage />} />
          <Route path="*" element={<NotFoundPage />} />
        </Route>
      </Route>

      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  )
}
