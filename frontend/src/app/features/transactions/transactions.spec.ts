import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Transactions } from './transactions';

const wallet = { id: '11111111-1111-4111-8111-111111111111', name: 'Principal', balance: '100.00', currency: 'BRL', createdAt: '2026-12-02T12:00:00Z' };
const category = { id: '22222222-2222-4222-8222-222222222222', name: 'Alimentação', type: 'EXPENSE', createdAt: wallet.createdAt };
const page = (items: unknown[]) => ({ items, pagination: { page: 0, size: 20, totalItems: items.length, totalPages: items.length ? 1 : 0 } });

describe('Manual transaction flow', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  function flushGets(statement: unknown[] = []) {
    for (const request of http.match(value => value.method === 'GET')) {
      request.flush(page(request.request.url === '/api/wallets' ? [wallet]
        : request.request.url === '/api/categories' ? [category] : statement));
    }
  }
  async function render() {
    const fixture = TestBed.createComponent(Transactions); await fixture.whenStable(); flushGets(); await fixture.whenStable();
    return { fixture, root: fixture.nativeElement as HTMLElement };
  }
  function pick(root: HTMLElement, label: string, id: string) {
    const target = [...root.querySelectorAll('label')].find(value => value.textContent?.trim() === label)!;
    const select = root.querySelector<HTMLSelectElement>(`#${target.htmlFor}`)!;
    select.value = id; select.dispatchEvent(new Event('change'));
  }
  function fill(root: HTMLElement) {
    pick(root, 'Carteira do lançamento', wallet.id); pick(root, 'Categoria do lançamento', category.id);
    const amount = root.querySelector<HTMLInputElement>('input[formcontrolname="amount"]')!;
    amount.value = '45,00'; amount.dispatchEvent(new Event('input'));
  }
  function submit(root: HTMLElement) { root.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true })); }

  it('does not claim success or submit before the required fields are valid', async () => {
    const { fixture, root } = await render(); submit(root); await fixture.whenStable();
    http.expectNone('/api/transactions'); expect(root.textContent).toContain('Confira os campos');
  });

  it('reuses the operation key after a failed response and blocks duplicate in-flight submission', async () => {
    const { fixture, root } = await render(); fill(root); submit(root); submit(root);
    const first = http.expectOne('/api/transactions'); const key = first.request.headers.get('Idempotency-Key');
    expect(key).toMatch(/^[0-9a-f-]{36}$/); expect(first.request.body.amount).toBe('45.00');
    const occurrence = first.request.body.occurredAt as string;
    first.flush({ code: 'FINANCE_DATABASE_UNAVAILABLE' }, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable(); expect(root.textContent).toContain('mesma chave');
    submit(root); const second = http.expectOne('/api/transactions'); expect(second.request.headers.get('Idempotency-Key')).toBe(key);
    const entry = { id: '33333333-3333-4333-8333-333333333333', walletId: wallet.id, walletName: wallet.name,
      categoryId: category.id, categoryName: category.name, type: 'EXPENSE', amount: '45.00', currency: 'BRL',
      occurredAt: occurrence, description: '', createdAt: wallet.createdAt };
    second.flush(entry); await fixture.whenStable(); flushGets([entry]); await fixture.whenStable();
    expect(root.textContent).toContain('Lançamento registrado.'); expect(root.textContent).toContain('R$ 45,00');
  });

  it('rejects reversed filter dates without querying a new statement', async () => {
    const { fixture, root } = await render();
    for (const [name, value] of [['from', '2026-12-02T12:00'], ['to', '2026-12-01T12:00']]) {
      const input = root.querySelector<HTMLInputElement>(`input[formcontrolname="${name}"]`)!;
      input.value = value!; input.dispatchEvent(new Event('input'));
    }
    root.querySelectorAll('form')[1]!.dispatchEvent(new Event('submit', { cancelable: true })); await fixture.whenStable();
    http.expectNone(value => value.url === '/api/transactions'); expect(root.textContent).toContain('fim deve ser posterior');
  });
});
