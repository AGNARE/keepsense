# Демо-данные KeepSense: наполняет пустую организацию через публичный API, действуя от лица разных ролей
# (владелец создаёт организацию, HR и руководитель выполняют разрешённые им операции — это же проверка матрицы прав).
# Запуск: powershell -ExecutionPolicy Bypass -File scripts/demo-seed.ps1 -BaseUrl http://127.0.0.1:8081
param(
    [string]$BaseUrl = "http://127.0.0.1:8081",
    [string]$OwnerEmail = "owner@keepsense.demo",
    [string]$OwnerPassword = "Str0ngPassw0rd!"
)

$ErrorActionPreference = "Stop"
$api = "$BaseUrl/api/v1"

function New-Session {
    $session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
    $token = (Invoke-WebRequest -Uri "$api/csrf" -WebSession $session -UseBasicParsing).RawContentStream.ToArray()
    $csrf = ([System.Text.Encoding]::UTF8.GetString($token) | ConvertFrom-Json).token
    return @{ Session = $session; Csrf = $csrf }
}

function Invoke-Api {
    param($Client, [string]$Method, [string]$Path, $Body)
    $headers = @{ 'X-XSRF-TOKEN' = $Client.Csrf }
    $params = @{
        Uri = "$api$Path"; Method = $Method; WebSession = $Client.Session; Headers = $headers
        UseBasicParsing = $true; TimeoutSec = 60
    }
    if ($null -ne $Body) {
        $params['Body'] = [System.Text.Encoding]::UTF8.GetBytes(($Body | ConvertTo-Json -Depth 10))
        $params['ContentType'] = 'application/json; charset=utf-8'
    }
    try {
        $response = Invoke-WebRequest @params
        $text = [System.Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray())
        if ($text) { return $text | ConvertFrom-Json }
        return $null
    } catch {
        $resp = $_.Exception.Response
        $code = if ($resp) { [int]$resp.StatusCode } else { 0 }
        $detail = ''
        try { $detail = [System.Text.Encoding]::UTF8.GetString($resp.GetResponseStream().ToArray()) } catch {}
        Write-Warning "$Method $Path -> $code $detail"
        return $null
    }
}

function Login([string]$Email, [string]$Password) {
    $client = New-Session
    Invoke-Api $client POST '/auth/login' @{ email = $Email; password = $Password } | Out-Null
    return $client
}

Write-Host '== Организация' -ForegroundColor Cyan
$owner = New-Session
$status = Invoke-Api $owner GET '/setup/status'
if (-not $status.configured) {
    $setup = Invoke-Api $owner POST '/setup' @{
        organizationName = 'Тенгир Групп'; currency = 'KGS'; timezone = 'Asia/Bishkek'
        fullName = 'Айгуль Осмонова'; email = $OwnerEmail; password = $OwnerPassword
    }
    if (-not $setup) { throw 'Не удалось создать организацию' }
} else {
    $owner = Login $OwnerEmail $OwnerPassword
}
$ownerEmployeeId = (Invoke-Api $owner GET '/me').user.employeeId
$ownerUserId = (Invoke-Api $owner GET '/me').user.id

function New-User {
    param($Client, [string]$FullName, [string]$Email, [string]$Role, [string]$ManagerId, [string]$Position,
          [string]$Grade, $Salary, [string]$HireDate)
    $invite = Invoke-Api $Client POST '/users/invite' @{
        fullName = $FullName; email = $Email; role = $Role; managerId = $ManagerId
        position = $Position; grade = $Grade; salary = $Salary; hireDate = $HireDate
    }
    if (-not $invite) { return $null }
    $token = $invite.activationPath.Split('/')[-1]
    $anonymous = New-Session
    Invoke-Api $anonymous POST '/auth/activate' @{ token = $token; password = 'Str0ngPassw0rd!' } | Out-Null
    return $invite.employeeId
}

Write-Host '== Пользователи' -ForegroundColor Cyan
$hrEmployeeId = New-User $owner 'Мария HR' 'hr@keepsense.demo' 'HR' $ownerEmployeeId 'HR-менеджер' 'SENIOR' 90000 '2024-02-01'
$managerEmployeeId = New-User $owner 'Данияр Абдиев' 'manager@keepsense.demo' 'MANAGER' $hrEmployeeId 'Руководитель разработки' 'LEAD' 120000 '2023-06-12'

$hr = Login 'hr@keepsense.demo' $OwnerPassword
$manager = Login 'manager@keepsense.demo' $OwnerPassword

$team = @(
    @{ name = 'Иван Петров'; email = 'ivan@keepsense.demo'; position = 'Backend-разработчик'; grade = 'MIDDLE'; salary = 75000; hire = '2025-01-15' },
    @{ name = 'Азамат Осмонов'; email = 'azamat@keepsense.demo'; position = 'Frontend-разработчик'; grade = 'MIDDLE'; salary = 72000; hire = '2024-09-02' },
    @{ name = 'Мария Ли'; email = 'maria@keepsense.demo'; position = 'QA-инженер'; grade = 'JUNIOR'; salary = 48000; hire = '2026-03-10' },
    @{ name = 'Эрмек Токтогулов'; email = 'ermek@keepsense.demo'; position = 'DevOps'; grade = 'SENIOR'; salary = 110000; hire = '2022-11-21' },
    @{ name = 'Айбек Садыков'; email = 'aibek@keepsense.demo'; position = 'Аналитик'; grade = 'MIDDLE'; salary = 80000; hire = '2025-07-01' },
    @{ name = 'Нурзада Асанова'; email = 'nurzada@keepsense.demo'; position = 'Дизайнер'; grade = 'JUNIOR'; salary = 45000; hire = '2026-05-04' }
)
$employeeIds = @()
foreach ($member in $team) {
    $id = New-User $hr $member.name $member.email 'EMPLOYEE' $managerEmployeeId $member.position $member.grade $member.salary $member.hire
    if ($id) { $employeeIds += $id }
}
Write-Host "Сотрудников: $($employeeIds.Count)"

Write-Host '== Проекты и задачи' -ForegroundColor Cyan
$projects = @(
    @{ name = 'Платформа'; description = 'Ядро продукта: API и веб-клиент' },
    @{ name = 'Мобильное приложение'; description = 'Клиент для iOS и Android' },
    @{ name = 'Аналитика'; description = 'Отчётность и дашборды' }
)
$projectIds = @()
foreach ($p in $projects) {
    $created = Invoke-Api $hr POST '/projects' @{
        name = $p.name; description = $p.description; ownerId = $managerEmployeeId
        plannedStart = (Get-Date).AddMonths(-2).ToString('yyyy-MM-dd'); plannedEnd = (Get-Date).AddMonths(2).ToString('yyyy-MM-dd')
    }
    if ($created) { $projectIds += $created.id }
}

$taskTitles = @('Ревью архитектуры', 'Оптимизация запросов', 'Экран профиля', 'Автотесты API', 'Миграция на новый кластер', 'Дашборд по рискам', 'Дизайн-система', 'Интеграция с почтой')
$priority = @('HIGH', 'NORMAL', 'CRITICAL', 'LOW')
$createdTasks = 0
$taskIds = @()
foreach ($projectId in $projectIds) {
    foreach ($employeeId in ($employeeIds | Get-Random -Count 4)) {
        $task = Invoke-Api $hr POST "/projects/$projectId/tasks" @{
            title = ($taskTitles | Get-Random); assigneeId = $employeeId; priority = ($priority | Get-Random)
            estimateHours = (8, 16, 24, 40 | Get-Random)
            plannedStart = (Get-Date).AddDays(-10).ToString('yyyy-MM-dd')
            dueDate = (Get-Date).AddDays((Get-Random -Minimum -12 -Maximum 25)).ToString('yyyy-MM-dd')
        }
        if ($task) { $createdTasks++; $taskIds += @{ id = $task.id; version = $task.version } }
    }
}
Write-Host "Задач: $createdTasks"

# Часть задач завершаем в срок — это даёт KPI и метрику on-time
$completed = 0
foreach ($task in ($taskIds | Get-Random -Count ([Math]::Min(6, $taskIds.Count)))) {
    $inProgress = Invoke-Api $hr POST "/tasks/$($task.id)/status" @{ status = 'IN_PROGRESS'; version = $task.version }
    if ($inProgress) {
        $done = Invoke-Api $hr POST "/tasks/$($task.id)/status" @{ status = 'DONE'; version = $inProgress.version }
        if ($done) { $completed++ }
    }
}
Write-Host "Завершено задач: $completed"

Write-Host '== Часы и отсутствия (HR)' -ForegroundColor Cyan
foreach ($employeeId in $employeeIds) {
    $overtime = Get-Random -Minimum 0 -Maximum 3
    for ($day = 1; $day -le 12; $day++) {
        $date = (Get-Date).AddDays(-$day)
        if ($date.DayOfWeek -in @('Saturday', 'Sunday')) { continue }
        Invoke-Api $hr POST '/time-entries' @{
            employeeId = $employeeId; date = $date.ToString('yyyy-MM-dd'); hours = (8 + $overtime); source = 'MANUAL'
        } | Out-Null
    }
}
Invoke-Api $hr POST '/absences' @{
    employeeId = $employeeIds[0]; dateFrom = (Get-Date).AddDays(-20).ToString('yyyy-MM-dd')
    dateTo = (Get-Date).AddDays(-18).ToString('yyyy-MM-dd'); type = 'VACATION'
} | Out-Null

Write-Host '== Оценки руководителя (MANAGER)' -ForegroundColor Cyan
$period = (Get-Date).AddMonths(-1).ToString('yyyy-MM-01')
$items = $employeeIds | ForEach-Object { @{ employeeId = $_; rating = (Get-Random -Minimum 3 -Maximum 6); comment = 'Оценка за месяц' } }
Invoke-Api $manager PUT "/ratings?period=$period" @{ period = $period; items = $items } | Out-Null

Write-Host '== Бюджет мотивации (владелец)' -ForegroundColor Cyan
Invoke-Api $owner POST '/budgets' @{
    periodStart = (Get-Date).ToString('yyyy-MM-01')
    periodEnd = (Get-Date -Day 1).AddMonths(1).AddDays(-1).ToString('yyyy-MM-dd')
    amount = 500000; currency = 'KGS'
} | Out-Null

Write-Host '== Пересчёт риска' -ForegroundColor Cyan
$job = Invoke-Api $hr POST '/risk/recalculate' $null
if ($job) { Write-Host "Задача пересчёта: $($job.jobId)" }
Start-Sleep -Seconds 4

Write-Host '== Действия: HR предлагает меры, руководитель — премию' -ForegroundColor Cyan
$radar = Invoke-Api $hr GET '/risk?size=50'
$createdActions = 0
foreach ($row in $radar.rows.items) {
    if ($row.level -notin @('HIGH', 'MEDIUM')) { continue }
    $isBonus = $row.level -eq 'MEDIUM'
    $body = @{
        employeeId = $row.employeeId
        type = if ($isBonus) { 'BONUS' } else { 'RETENTION_MEASURE' }
        title = if ($isBonus) { 'Премия за вклад' } else { 'Разговор 1:1 о перспективах' }
        description = 'Решение по данным радара рисков: обсудить нагрузку, договориться о приоритетах и поддержке.'
        dueDate = (Get-Date).AddDays(14).ToString('yyyy-MM-dd')
    }
    if ($isBonus) { $body.rewardLevel = 'M' } else { $body.measureTypeCode = 'ONE_ON_ONE' }
    $action = Invoke-Api $hr POST '/actions' $body
    if ($action) { $createdActions++ }
    if ($createdActions -ge 6) { break }
}
Write-Host "Действий: $createdActions"

Write-Host ''
Write-Host "Готово. Владелец: $OwnerEmail / $OwnerPassword" -ForegroundColor Green
Write-Host 'HR: hr@keepsense.demo, руководитель: manager@keepsense.demo, сотрудник: ivan@keepsense.demo — пароль Str0ngPassw0rd!'
