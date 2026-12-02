import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Account } from './account';

describe('Account', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [Account], providers: [
      provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
    ] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('loads only the current profile and does not invent financial data', async () => {
    const fixture = TestBed.createComponent(Account);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('Carregando seus dados');
    http.expectOne('/api/users/me').flush({ id: '0e451b8a-4108-40fd-84b1-663910c0c490',
      email: 'person@example.com', role: 'USER', createdAt: '2026-12-01T12:00:00Z' });
    await fixture.whenStable();
    expect(page.textContent).toContain('person@example.com');
    expect(page.textContent).toContain('etapa 3');
  });

  it('allows retry after temporary database unavailability', async () => {
    const fixture = TestBed.createComponent(Account);
    http.expectOne('/api/users/me').flush({ code: 'AUTH_DATABASE_UNAVAILABLE' },
      { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('temporariamente indisponível');
    page.querySelector<HTMLButtonElement>('button')!.click();
    http.expectOne('/api/users/me').flush({ id: '0e451b8a-4108-40fd-84b1-663910c0c490',
      email: 'person@example.com', role: 'USER', createdAt: '2026-12-01T12:00:00Z' });
    await fixture.whenStable();
    expect(page.textContent).toContain('person@example.com');
  });
});
