import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Home } from './home';

describe('Home', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Home],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function render() {
    const fixture = TestBed.createComponent(Home);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const button = page.querySelector('button') as HTMLButtonElement;
    return { fixture, page, button };
  }

  it('does not claim the backend is available before checking', async () => {
    const { page } = await render();
    expect(page.querySelector('h1')?.textContent).toContain('Sua organização financeira');
    expect(page.querySelector('[role="status"]')?.textContent).toContain('ainda não verificada');
    http.expectNone('/actuator/health/readiness');
  });

  it('shows loading and then actual readiness', async () => {
    const { fixture, page, button } = await render();
    button.click();
    await fixture.whenStable();
    expect(button.disabled).toBe(true);
    expect(page.querySelector('[role="status"]')?.textContent).toContain('Verificando');

    const request = http.expectOne('/actuator/health/readiness');
    expect(request.request.method).toBe('GET');
    request.flush({ status: 'UP' });
    await fixture.whenStable();

    expect(button.disabled).toBe(false);
    expect(page.querySelector('[role="status"]')?.textContent).toContain('Backend disponível');
  });

  it('allows retry after an unavailable backend', async () => {
    const { fixture, page, button } = await render();
    button.click();
    http.expectOne('/actuator/health/readiness').flush({ status: 'DOWN' }, {
      status: 503, statusText: 'Service Unavailable',
    });
    await fixture.whenStable();
    expect(page.querySelector('[role="status"]')?.textContent).toContain('Backend indisponível');
    expect(button.textContent).toContain('Tentar novamente');

    button.click();
    http.expectOne('/actuator/health/readiness').flush({ status: 'UP' });
    await fixture.whenStable();
    expect(page.querySelector('[role="status"]')?.textContent).toContain('Backend disponível');
  });

  it('does not trust an invalid successful HTTP response', async () => {
    const { fixture, page, button } = await render();
    button.click();
    http.expectOne('/actuator/health/readiness').flush({ message: 'looks good' });
    await fixture.whenStable();
    expect(page.querySelector('[role="status"]')?.textContent).toContain('Backend indisponível');
  });

  it('handles a network failure without exposing technical details', async () => {
    const { fixture, page, button } = await render();
    button.click();
    http.expectOne('/actuator/health/readiness').error(new ProgressEvent('error'));
    await fixture.whenStable();
    expect(page.querySelector('[role="status"]')?.textContent).toContain('Verifique se a API');
    expect(button.disabled).toBe(false);
  });

  it('does not treat a non-UP health status as available', async () => {
    const { fixture, page, button } = await render();
    button.click();
    http.expectOne('/actuator/health/readiness').flush({ status: 'OUT_OF_SERVICE' });
    await fixture.whenStable();
    expect(page.querySelector('[role="status"]')?.textContent).toContain('Backend indisponível');
  });
});
