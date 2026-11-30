import { Link, Route, Routes } from 'react-router-dom'
import { AppLayout } from './AppLayout'
import { RequireAuth, RequirePermission, ForbiddenPage } from './guards'
import { LoginPage } from '@/features/identity/pages/LoginPage'
import { SetupPage } from '@/features/identity/pages/SetupPage'
import { ActivatePage } from '@/features/identity/pages/ActivatePage'
import { QueuePage } from '@/features/queue/QueuePage'
import { NotFoundPage } from '@/features/errors/ErrorPages'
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
            <Route path="people" element={<ComingSoon title="Люди" stage="M2" />} />
            <Route path="people/:id" element={<ComingSoon title="Карточка сотрудника" stage="M2" />} />
          </Route>

          <Route element={<RequirePermission permission="risk.read" />}>
            <Route path="risk" element={<ComingSoon title="Радар рисков" stage="M3" />} />
            <Route path="risk/simulate" element={<ComingSoon title="Что если" stage="M3" />} />
          </Route>

          <Route element={<RequirePermission permission="action.read" />}>
            <Route path="actions" element={<ComingSoon title="Действия" stage="M4" />} />
            <Route path="actions/:id" element={<ComingSoon title="Карточка действия" stage="M4" />} />
          </Route>

          <Route element={<RequirePermission permission="project.read" />}>
            <Route path="projects" element={<ComingSoon title="Проекты" stage="M2" />} />
            <Route path="projects/:id" element={<ComingSoon title="Доска проекта" stage="M2" />} />
            <Route path="projects/:id/timeline" element={<ComingSoon title="План-график" stage="M2" />} />
          </Route>

          <Route element={<RequirePermission permission="timeentry.write" />}>
            <Route path="time" element={<ComingSoon title="Часы и отсутствия" stage="M2" />} />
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
            <Route path="metrics/outcomes" element={<ComingSoon title="Результаты мер" stage="M4" />} />
          </Route>

          <Route
            element={
              <RequirePermission
                anyOf={['org.settings.manage', 'user.manage', 'audit.read', 'import.run', 'budget.read']}
              />
            }
          >
            <Route path="system" element={<ComingSoon title="Система" stage="M6" />} />
            <Route path="system/settings" element={<ComingSoon title="Настройки" stage="M6" />} />
            <Route path="system/model" element={<ComingSoon title="Модель" stage="M3" />} />
            <Route path="system/budget" element={<ComingSoon title="Бюджет" stage="M4" />} />
            <Route path="system/users" element={<ComingSoon title="Пользователи" stage="M1" />} />
            <Route path="system/import" element={<ComingSoon title="Импорт" stage="M6" />} />
            <Route path="system/audit" element={<ComingSoon title="Журнал" stage="M5" />} />
          </Route>

          <Route path="profile" element={<ComingSoon title="Мой профиль" stage="M5" />} />
          <Route path="me/data" element={<ComingSoon title="Мои данные и как они используются" stage="M5" />} />
          <Route path="me/tasks" element={<ComingSoon title="Мои задачи" stage="M2" />} />
          <Route path="me/rewards" element={<ComingSoon title="Мои поощрения" stage="M4" />} />
          <Route path="ratings" element={<ComingSoon title="Оценка за месяц" stage="M2" />} />
          <Route path="forbidden" element={<ForbiddenPage />} />
          <Route path="*" element={<NotFoundPage />} />
        </Route>
      </Route>

      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  )
}
