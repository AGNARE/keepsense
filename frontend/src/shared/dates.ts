import { addDays, format, isValid, parseISO, startOfMonth, startOfWeek, subMonths } from 'date-fns'
import { ru } from 'date-fns/locale'

/** Даты API — LocalDate (`YYYY-MM-DD`), расчёты — в календаре пользователя (ТЗ 10.1). */
export const ISO_DATE = 'yyyy-MM-dd'

export function toIso(date: Date): string {
  return format(date, ISO_DATE)
}

export function todayIso(): string {
  return toIso(new Date())
}

export function parseIso(value: string | null | undefined): Date | null {
  if (!value) return null
  const date = parseISO(value)
  return isValid(date) ? date : null
}

/** Начало недели — понедельник (рабочий календарь по умолчанию Пн–Пт). */
export function weekStartIso(anchor?: string): string {
  const date = parseIso(anchor) ?? new Date()
  return toIso(startOfWeek(date, { weekStartsOn: 1 }))
}

export function addDaysIso(iso: string, count: number): string {
  const date = parseIso(iso) ?? new Date()
  return toIso(addDays(date, count))
}

const WEEKDAYS = ['Пн', 'Вт', 'Ср', 'Чт', 'Пт', 'Сб', 'Вс']

export interface WeekDay {
  iso: string
  dayOfMonth: number
  weekday: string
  isWeekend: boolean
  isToday: boolean
}

export function weekDates(weekStart: string): WeekDay[] {
  const start = parseIso(weekStart) ?? new Date()
  const today = todayIso()
  return Array.from({ length: 7 }, (_, index) => {
    const date = addDays(start, index)
    const iso = toIso(date)
    return {
      iso,
      dayOfMonth: date.getDate(),
      weekday: WEEKDAYS[index] ?? '',
      isWeekend: index >= 5,
      isToday: iso === today,
    }
  })
}

export function formatDateRu(value: string | null | undefined, pattern = 'd MMM'): string {
  const date = parseIso(value ?? undefined)
  if (!date) return '—'
  return format(date, pattern, { locale: ru })
}

export function formatRangeRu(from: string | null | undefined, to: string | null | undefined): string {
  const fromDate = parseIso(from ?? undefined)
  const toDate = parseIso(to ?? undefined)
  if (!fromDate && !toDate) return '—'
  if (fromDate && toDate) {
    const sameMonth = fromDate.getMonth() === toDate.getMonth() && fromDate.getFullYear() === toDate.getFullYear()
    return `${format(fromDate, sameMonth ? 'd' : 'd MMM', { locale: ru })} — ${format(toDate, 'd MMM yyyy', {
      locale: ru,
    })}`
  }
  return formatDateRu(from ?? to ?? undefined, 'd MMM yyyy')
}

/** Период оценок — `YYYY-MM` (FR-SIG-4). */
export function monthPeriod(date: Date = new Date()): string {
  return format(startOfMonth(date), 'yyyy-MM')
}

export function previousMonthPeriod(period: string): string {
  const date = parseIso(`${period}-01`) ?? new Date()
  return format(subMonths(date, 1), 'yyyy-MM')
}

export function monthLabel(period: string): string {
  const date = parseIso(`${period}-01`)
  return date ? format(date, 'LLLL yyyy', { locale: ru }) : period
}

export function monthOptions(count = 6): string[] {
  const current = startOfMonth(new Date())
  return Array.from({ length: count }, (_, index) => format(subMonths(current, index), 'yyyy-MM'))
}

export function dayIndexInWeek(weekStart: string, iso: string): number {
  const start = parseIso(weekStart)
  const date = parseIso(iso)
  if (!start || !date) return -1
  return Math.round((date.getTime() - start.getTime()) / 86_400_000)
}
