import { HttpErrorResponse } from '@angular/common/http';
import { apiErrorOf, describeHttpError } from './http-error';

const apiBody = (over: Record<string, unknown> = {}) => ({
  timestamp: '2026-12-14T10:00:00Z',
  status: 400,
  error: 'Bad Request',
  code: 'VALIDATION_FAILED',
  message: 'İstek doğrulanamadı',
  path: '/api/transactions',
  correlationId: 'abcdef12-3456-7890-abcd-ef1234567890',
  ...over,
});

const httpError = (status: number, error: unknown) =>
  new HttpErrorResponse({ status, error, url: '/api/transactions' });

describe('describeHttpError', () => {
  it('sunucuya hiç ulaşılamazsa (status 0) bağlantı mesajı verir', () => {
    expect(describeHttpError(httpError(0, new ProgressEvent('error')))).toEqual({
      message: 'Sunucuya ulaşılamıyor',
      detail: 'İnternet bağlantınızı kontrol edip tekrar deneyin.',
    });
  });

  it('4xx\'te backend\'in Türkçe mesajını gösterir', () => {
    const error = httpError(409, apiBody({ status: 409, code: 'BUDGET_EXISTS', message: 'Bu ay için bütçe zaten var' }));

    expect(describeHttpError(error)).toEqual({ message: 'Bu ay için bütçe zaten var' });
  });

  it('4xx gövdesi standart değilse genel mesaja düşer', () => {
    expect(describeHttpError(httpError(400, '<html>Bad Request</html>'))).toEqual({ message: 'İstek işlenemedi' });
  });

  it('5xx\'te iç mesajı göstermez, correlation id\'nin ilk 8 karakterini destek kodu yapar', () => {
    const error = httpError(500, apiBody({ status: 500, code: 'INTERNAL_ERROR', message: 'NullPointerException at ...' }));

    const text = describeHttpError(error);

    expect(text.message).toBe('Bir sorun oluştu, lütfen daha sonra tekrar deneyin');
    expect(text.detail).toBe('Destek kodu: abcdef12');
    expect(JSON.stringify(text)).not.toContain('NullPointer');
  });

  it('5xx gövdesi yoksa destek kodu da yoktur', () => {
    expect(describeHttpError(httpError(503, null))).toEqual({
      message: 'Bir sorun oluştu, lütfen daha sonra tekrar deneyin',
      detail: undefined,
    });
  });

  it('HTTP dışı hatada genel mesaj verir', () => {
    expect(describeHttpError(new TypeError('x is undefined'))).toEqual({ message: 'Beklenmeyen bir hata oluştu' });
  });
});

describe('apiErrorOf', () => {
  it('standart gövdeyi döner, değilse null', () => {
    expect(apiErrorOf(httpError(400, apiBody()))?.code).toBe('VALIDATION_FAILED');
    expect(apiErrorOf(httpError(400, { foo: 1 }))).toBeNull();
    expect(apiErrorOf(new Error('x'))).toBeNull();
  });
});
