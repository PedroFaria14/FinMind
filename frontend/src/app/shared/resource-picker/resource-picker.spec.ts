import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ResourcePicker } from './resource-picker';

describe('Paginated resource picker', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  it('preserves an explicit selection while browsing another options page', async () => {
    const fixture = TestBed.createComponent(ResourcePicker);
    fixture.componentRef.setInput('kind', 'wallet'); fixture.componentRef.setInput('label', 'Carteiras');
    await fixture.whenStable();
    const wallet = { id: '11111111-1111-4111-8111-111111111111', name: 'Principal', balance: '10.00', currency: 'BRL', createdAt: '2026-12-02T12:00:00Z' };
    http.expectOne(value => value.url === '/api/wallets').flush({ items: [wallet], pagination: { page: 0, size: 20, totalItems: 21, totalPages: 2 } });
    await fixture.whenStable();
    const root = fixture.nativeElement as HTMLElement; const select = root.querySelector('select')!;
    select.value = wallet.id; select.dispatchEvent(new Event('change')); fixture.componentRef.setInput('value', wallet.id);
    await fixture.whenStable();
    root.querySelector<HTMLButtonElement>('button[aria-label="Carteiras — próxima página"]')!.click();
    const request = http.expectOne(value => value.url === '/api/wallets'); expect(request.request.params.get('page')).toBe('1');
    request.flush({ items: [], pagination: { page: 1, size: 20, totalItems: 21, totalPages: 2 } }); await fixture.whenStable();
    expect(select.value).toBe(wallet.id);
    expect(root.textContent).toContain('Principal');
  });
  it('cancels a previous category request when the required type changes', async () => {
    const fixture = TestBed.createComponent(ResourcePicker);
    fixture.componentRef.setInput('kind', 'category'); fixture.componentRef.setInput('label', 'Categoria');
    fixture.componentRef.setInput('type', 'INCOME'); await fixture.whenStable();
    const old = http.expectOne(value => value.url === '/api/categories');
    fixture.componentRef.setInput('type', 'EXPENSE'); await fixture.whenStable(); expect(old.cancelled).toBe(true);
    const current = http.expectOne(value => value.url === '/api/categories'); expect(current.request.params.get('type')).toBe('EXPENSE');
    current.flush({ items: [], pagination: { page: 0, size: 20, totalItems: 0, totalPages: 0 } });
  });
});
