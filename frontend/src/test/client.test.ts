import { describe, expect, it } from 'vitest'
import { http, HttpResponse } from 'msw'
import { ApiError, request } from '@/api/client'
import { server } from '@/test/server'

describe('ApiError и Problem JSON', () => {
  it('берёт сообщение, код и поля из ответа сервера', () => {
    const error = new ApiError(403, {
      status: 403,
      code: 'ACCESS_DENIED',
      detail: 'Сотрудник вне вашей области видимости',
      requestId: 'req-42',
      errors: [{ field: 'email', code: 'INVALID', message: 'Некорректный адрес' }],
    })

    expect(error).toBeInstanceOf(Error)
    expect(error.message).toBe('Сотрудник вне вашей области видимости')
    expect(error.status).toBe(403)
    expect(error.code).toBe('ACCESS_DENIED')
    expect(error.requestId).toBe('req-42')
    expect(error.fields).toEqual([{ field: 'email', message: 'Некорректный адрес' }])
  })

  it('разбирает Problem JSON из ответа request()', async () => {
    server.use(
      http.get('/api/v1/employees/emp-1', () =>
        HttpResponse.json(
          { status: 409, code: 'CONFLICT_VERSION', detail: 'Задача изменена другим пользователем' },
          { status: 409 },
        ),
      ),
    )

    await expect(request('/employees/emp-1')).rejects.toMatchObject({
      name: 'ApiError',
      status: 409,
      code: 'CONFLICT_VERSION',
      message: 'Задача изменена другим пользователем',
    })
  })

  it('без тела ответа даёт понятное сообщение по статусу', async () => {
    server.use(http.get('/api/v1/health', () => new HttpResponse(null, { status: 500 })))

    const error = await request('/health').catch((caught: unknown) => caught)
    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).code).toBe('INTERNAL_ERROR')
    expect((error as ApiError).message).toMatch(/Сервис временно недоступен/)
  })
})
