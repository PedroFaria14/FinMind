import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Wallets } from '../wallets/wallets';
import { Categories } from '../categories/categories';

const wallet = { id: '11111111-1111-4111-8111-111111111111', name: 'Principal', balance: '0.00', currency: 'BRL', createdAt: '2026-12-02T12:00:00Z' };
const page = (items: unknown[]) => ({ items, pagination: { page: 0, size: 20, totalItems: items.length, totalPages: items.length ? 1 : 0 } });

describe('Financial catalogs', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  it('creates a zero-balance wallet and reloads the actual list', async () => {
    const fixture = TestBed.createComponent(Wallets); await fixture.whenStable();
    http.expectOne(value => value.url === '/api/wallets').flush(page([])); await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    const input = root.querySelector<HTMLInputElement>('input')!; input.value = 'Principal'; input.dispatchEvent(new Event('input'));
    root.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    http.expectOne('/api/wallets').flush(wallet);
    http.expectOne(value => value.url === '/api/wallets').flush(page([wallet])); await fixture.whenStable();
    expect(root.textContent).toContain('Carteira criada com saldo zero.');
    expect(root.textContent).toContain('R$ 0,00');
  });
  it('does not submit a blank name', async () => {
    const fixture = TestBed.createComponent(Wallets); await fixture.whenStable();
    http.expectOne(value => value.url === '/api/wallets').flush(page([]));
    const root = fixture.nativeElement as HTMLElement;
    root.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true })); await fixture.whenStable();
    http.expectNone('/api/wallets');
    expect(root.querySelector('mat-error')?.textContent).toContain('1 a 80');
  });
  it('creates a category using the explicit income/expense type', async () => {
    const fixture = TestBed.createComponent(Categories); await fixture.whenStable();
    http.expectOne(value => value.url === '/api/categories').flush(page([])); await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement;
    const input = root.querySelector<HTMLInputElement>('input')!; input.value = 'Salário'; input.dispatchEvent(new Event('input'));
    const select = root.querySelector('select')!; select.value = 'INCOME'; select.dispatchEvent(new Event('change'));
    root.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    const request = http.expectOne('/api/categories'); expect(request.request.body.type).toBe('INCOME');
    const category = { id: wallet.id, name: 'Salário', type: 'INCOME', createdAt: wallet.createdAt };
    request.flush(category); http.expectOne(value => value.url === '/api/categories').flush(page([category]));
    await fixture.whenStable(); expect(root.textContent).toContain('Categoria criada.'); expect(root.textContent).toContain('Receita');
  });
});
