import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { FinanceApi } from './finance-api';
import { TransactionInput } from './finance-models';

describe('Finance API', () => {
  let api: FinanceApi;
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(FinanceApi); http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  it('sends strings and an explicit operation key without automatically retrying writes', () => {
    const body: TransactionInput = { walletId: '11111111-1111-4111-8111-111111111111', categoryId: '22222222-2222-4222-8222-222222222222',
      type: 'INCOME', amount: '99999999999999999.99', occurredAt: '2026-12-02T12:00:00Z', description: '' };
    const onError = vi.fn();
    api.createTransaction(body, '33333333-3333-4333-8333-333333333333').subscribe({ error: onError });
    const request = http.expectOne('/api/transactions');
    expect(request.request.headers.get('Idempotency-Key')).toBe('33333333-3333-4333-8333-333333333333');
    expect(request.request.body.amount).toBe(body.amount);
    request.flush({}, { status: 503, statusText: 'Unavailable' });
    expect(onError).toHaveBeenCalledOnce();
    http.expectNone('/api/transactions');
  });
  it('uses bounded pages and explicit query filters', () => {
    api.transactions(2, { type: 'INCOME', from: '2026-12-01T00:00:00Z' }).subscribe();
    const request = http.expectOne(value => value.url === '/api/transactions');
    expect(request.request.params.get('page')).toBe('2'); expect(request.request.params.get('size')).toBe('20');
    expect(request.request.params.get('type')).toBe('INCOME');
    expect(request.request.params.has('userId')).toBe(false);
    request.flush({ items: [], pagination: { page: 2, size: 20, totalItems: 0, totalPages: 0 } });
  });
});
