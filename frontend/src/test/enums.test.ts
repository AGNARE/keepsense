import { describe, expect, it } from 'vitest'
import {
  ABSENCE_TYPES,
  ACTION_STATUSES,
  ACTION_TYPES,
  EMPLOYEE_STATUSES,
  FEATURES,
  GRADES,
  ONE_ON_ONE_STATUSES,
  OUTCOMES,
  PRIORITIES,
  REWARD_LEVELS,
  RISK_LEVELS,
  ROLES,
  TASK_STATUSES,
  TIME_SOURCES,
  USER_STATUSES,
  money,
  plural,
} from '@/shared/enums'

interface Dictionary {
  [code: string]: { label: string; tone: string }
}

const DICTIONARIES: [string, Dictionary][] = [
  ['ROLES', ROLES],
  ['RISK_LEVELS', RISK_LEVELS],
  ['ACTION_STATUSES', ACTION_STATUSES],
  ['ACTION_TYPES', ACTION_TYPES],
  ['OUTCOMES', OUTCOMES],
  ['TASK_STATUSES', TASK_STATUSES],
  ['PRIORITIES', PRIORITIES],
  ['GRADES', GRADES],
  ['EMPLOYEE_STATUSES', EMPLOYEE_STATUSES],
  ['ONE_ON_ONE_STATUSES', ONE_ON_ONE_STATUSES],
  ['ABSENCE_TYPES', ABSENCE_TYPES],
  ['TIME_SOURCES', TIME_SOURCES],
  ['USER_STATUSES', USER_STATUSES],
  ['REWARD_LEVELS', REWARD_LEVELS],
]

const CODE_PATTERN = /^[A-Z_]{3,}$/

describe('словарь перечислений (UX-8)', () => {
  it.each(DICTIONARIES)('%s: у каждого кода есть русская подпись и тон', (_name, dictionary) => {
    Object.entries(dictionary).forEach(([code, meta]) => {
      expect(meta.label.trim().length).toBeGreaterThan(0)
      expect(meta.tone).toMatch(/^(neutral|ok|warn|danger|brand|ai|outline)$/)
      if (CODE_PATTERN.test(code)) {
        expect(meta.label).not.toBe(code)
        expect(meta.label).not.toMatch(CODE_PATTERN)
      }
    })
  })

  it('семь признаков модели идут в фиксированном порядке (ТЗ 5.1)', () => {
    expect(Object.keys(FEATURES)).toEqual([
      'salary_ratio',
      'workload_index',
      'kpi_score',
      'tenure_months',
      'satisfaction',
      'missed_1on1_ratio',
      'overtime_ratio',
    ])
  })
})

describe('форматирование', () => {
  it('склоняет по правилам русского языка', () => {
    expect(plural(1, 'сотрудник', 'сотрудника', 'сотрудников')).toBe('сотрудник')
    expect(plural(2, 'сотрудник', 'сотрудника', 'сотрудников')).toBe('сотрудника')
    expect(plural(5, 'сотрудник', 'сотрудника', 'сотрудников')).toBe('сотрудников')
    expect(plural(21, 'сотрудник', 'сотрудника', 'сотрудников')).toBe('сотрудник')
  })

  it('показывает сумму с валютой и не подставляет подпись при пустом значении', () => {
    expect(money('15000.00', 'KGS')).toMatch(/^15\s?000 KGS$/)
    expect(money(undefined, 'KGS')).toBe('—')
    expect(money('не число', 'KGS')).toBe('—')
  })
})
