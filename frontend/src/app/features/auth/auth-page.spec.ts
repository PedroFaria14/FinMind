import { Component } from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthPage } from './auth-page';
import { authInterceptor } from '../../core/auth/auth-interceptor';

@Component({ template: '<h1>Área autenticada de teste</h1>' })
class TestAccount {}

describe('Authentication pages', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [
      provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting(),
      provideRouter([
        { path: 'login', component: AuthPage, data: { mode: 'login' } },
        { path: 'register', component: AuthPage, data: { mode: 'register' } },
        { path: 'account', component: TestAccount },
      ]),
    ] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  function fill(page: HTMLElement, field: string, value: string) {
    const input = page.querySelector<HTMLInputElement>(`input[formcontrolname="${field}"]`)!;
    input.value = value;
    input.dispatchEvent(new Event('input', { bubbles: true }));
  }
  function submit(page: HTMLElement) {
    page.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
  }

  it('does not submit an invalid form or mismatched confirmation', async () => {
    const harness = await RouterTestingHarness.create('/register');
    const page = harness.routeNativeElement!;
    submit(page);
    fill(page, 'email', 'person@example.com');
    fill(page, 'password', 'local-test-password');
    fill(page, 'confirmation', 'different-password');
    submit(page);
    harness.detectChanges();
    expect(page.textContent).toContain('As senhas devem ser iguais.');
    http.expectNone('/api/auth/register');
  });

  it('normalizes email, registers and asks for a separate login without putting email in the URL', async () => {
    const harness = await RouterTestingHarness.create('/register');
    const page = harness.routeNativeElement!;
    fill(page, 'email', '  Person@Example.COM  ');
    fill(page, 'password', 'local-test-password');
    fill(page, 'confirmation', 'local-test-password');
    submit(page);
    const request = http.expectOne('/api/auth/register');
    expect(request.request.body.email).toBe('person@example.com');
    request.flush({ id: '0e451b8a-4108-40fd-84b1-663910c0c490', email: 'person@example.com',
      role: 'USER', createdAt: '2026-12-01T12:00:00Z' });
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/login?registered=1');
    expect(harness.routeNativeElement?.textContent).toContain('Conta criada com sucesso');
  });

  it('prevents duplicate submissions and presents a uniform login failure', async () => {
    const harness = await RouterTestingHarness.create('/login');
    const page = harness.routeNativeElement!;
    fill(page, 'email', 'person@example.com');
    fill(page, 'password', 'local-test-password');
    submit(page);
    submit(page);
    harness.detectChanges();
    expect(page.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(true);
    http.expectOne('/api/auth/login').flush({ code: 'AUTH_INVALID_CREDENTIALS', detail: 'must-not-be-echoed' },
      { status: 401, statusText: 'Unauthorized' });
    await harness.fixture.whenStable();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('E-mail ou senha inválidos.');
    expect(page.textContent).not.toContain('must-not-be-echoed');
    expect(page.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(false);
  });

  it('shows server validation on the corresponding field without exposing rejected values', async () => {
    const harness = await RouterTestingHarness.create('/login');
    const page = harness.routeNativeElement!;
    fill(page, 'email', 'person@example.com');
    fill(page, 'password', 'local-test-password');
    submit(page);
    http.expectOne('/api/auth/login').flush({ code: 'VALIDATION_ERROR', details: [
      { field: 'email', message: 'Informe um e-mail válido.' },
    ] }, { status: 400, statusText: 'Bad Request' });
    await harness.fixture.whenStable();
    expect(page.querySelector('mat-error')?.textContent).toContain('Informe um e-mail válido.');
  });

  it('explains rate limiting and an expired session', async () => {
    const harness = await RouterTestingHarness.create('/login?expired=1');
    const page = harness.routeNativeElement!;
    expect(page.textContent).toContain('Sua sessão terminou');
    fill(page, 'email', 'person@example.com');
    fill(page, 'password', 'local-test-password');
    submit(page);
    http.expectOne('/api/auth/login').flush({ code: 'AUTH_RATE_LIMITED' },
      { status: 429, statusText: 'Too Many Requests', headers: { 'Retry-After': '60' } });
    await harness.fixture.whenStable();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('Muitas tentativas');
  });

  it('updates the session notice when only query parameters change on the login route', async () => {
    const harness = await RouterTestingHarness.create('/login');
    expect(harness.routeNativeElement?.textContent).not.toContain('Sua sessão terminou');
    await harness.navigateByUrl('/login?expired=1');
    expect(harness.routeNativeElement?.textContent).toContain('Sua sessão terminou');
  });
});
