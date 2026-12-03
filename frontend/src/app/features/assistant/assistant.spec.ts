import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Assistant } from './assistant';

const wallet = { id: '11111111-1111-4111-8111-111111111111', name: 'Principal', balance: '100.00', currency: 'BRL', createdAt: '2026-12-02T12:00:00Z' };
const category = { id: '22222222-2222-4222-8222-222222222222', name: 'Alimentação', type: 'EXPENSE', createdAt: wallet.createdAt };
const pending = { commandId: '33333333-3333-4333-8333-333333333333', status: 'PENDING', intent: 'PROPOSE_EXPENSE', mode: 'MOCK', timeZone: 'America/Sao_Paulo',
  message: 'Proposta criada, sem alteração no saldo.', createdAt: wallet.createdAt, expiresAt: '2026-12-02T12:10:00Z', proposal: {
    walletId: wallet.id, walletName: wallet.name, categoryId: category.id, categoryName: category.name, type: 'EXPENSE', amount: '45.00', currency: 'BRL',
    referenceDate: '2026-12-02', occurredAt: '2026-12-02T03:00:00Z' } };
const page = (items: unknown[]) => ({ items, pagination: { page: 0, size: 20, totalItems: items.length, totalPages: items.length ? 1 : 0 } });

describe('Text assistant UI', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  async function render(mode = 'MOCK') {
    const fixture = TestBed.createComponent(Assistant); await fixture.whenStable();
    http.expectOne(value => value.url === '/api/assistant/history').flush({ ...page([]), mode, providerConsentRequired: mode !== 'MOCK' });
    await fixture.whenStable(); flushOptions(); await fixture.whenStable();
    return { fixture, root: fixture.nativeElement as HTMLElement };
  }
  function flushOptions() {
    for (const request of http.match(value => value.url === '/api/wallets' || value.url === '/api/categories')) {
      request.flush(page(request.request.url === '/api/wallets' ? [wallet] : [category]));
    }
  }
  function send(root: HTMLElement) {
    const message = root.querySelector<HTMLTextAreaElement>('textarea')!; message.value = 'Gastei 45 hoje'; message.dispatchEvent(new Event('input'));
    root.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
  }
  it('labels the mock mode and never confirms a proposal automatically', async () => {
    const { fixture, root } = await render(); expect(root.textContent).toContain('Modo simulado');
    send(root); http.expectOne('/api/assistant/chat').flush(pending);
    http.expectOne(value => value.url === '/api/assistant/history').flush({ ...page([pending]), mode: 'MOCK', providerConsentRequired: false });
    await fixture.whenStable(); expect(root.textContent).toContain('R$ 45,00'); expect(root.textContent).not.toContain('Lançamento persistido');
    expect(root.querySelector('textarea')?.getAttribute('aria-invalid')).not.toBe('true');
    http.expectNone(value => value.url.endsWith('/confirm'));
  });
  it.each(['OPENAI', 'GEMINI'])('requires consent before a %s chat request', async mode => {
    const { fixture, root } = await render(mode); send(root); await fixture.whenStable();
    expect(root.textContent).toContain(mode === 'GEMINI' ? 'Google Gemini' : 'OpenAI');
    http.expectNone('/api/assistant/chat'); expect(root.textContent).toContain('Autorize o envio');
    const consent = root.querySelector<HTMLInputElement>('input[type="checkbox"]')!; consent.checked = true; consent.dispatchEvent(new Event('change'));
    send(root); const request = http.expectOne('/api/assistant/chat'); expect(request.request.body.providerConsent).toBe(true);
    request.flush({ ...pending, mode });
    http.expectOne(value => value.url === '/api/assistant/history').flush({ ...page([]), mode, providerConsentRequired: true });
    await fixture.whenStable(); expect(consent.checked).toBe(false);
  });
  it('blocks duplicate confirmation clicks and only shows a persisted result after the server reply', async () => {
    const { fixture, root } = await render(); send(root); http.expectOne('/api/assistant/chat').flush(pending);
    http.expectOne(value => value.url === '/api/assistant/history').flush({ ...page([pending]), mode: 'MOCK', providerConsentRequired: false });
    await fixture.whenStable(); const button = [...root.querySelectorAll('button')].find(item => item.textContent?.includes('Confirmar lançamento'))!;
    button.click(); button.click(); const request = http.expectOne(`/api/assistant/commands/${pending.commandId}/confirm`);
    expect(root.textContent).not.toContain('Lançamento persistido');
    const confirmed = { ...pending, status: 'CONFIRMED', transactionId: '44444444-4444-4444-8444-444444444444', message: 'Lançamento confirmado.' };
    request.flush(confirmed); http.expectOne(value => value.url === '/api/assistant/history').flush({ ...page([confirmed]), mode: 'MOCK', providerConsentRequired: false });
    await fixture.whenStable(); flushOptions(); await fixture.whenStable(); expect(root.textContent).toContain('Lançamento persistido:');
  });
  it('does not reuse an OpenAI consent after the server switches to Gemini', async () => {
    const { fixture, root } = await render('OPENAI');
    const consent = root.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    consent.checked = true; consent.dispatchEvent(new Event('change')); await fixture.whenStable();
    [...root.querySelectorAll('button')].find(button => button.textContent?.includes('Atualizar histórico'))!.click();
    http.expectOne(value => value.url === '/api/assistant/history').flush({ ...page([]), mode: 'GEMINI', providerConsentRequired: true });
    await fixture.whenStable(); expect(consent.checked).toBe(false); expect(root.textContent).toContain('Google Gemini');
    send(root); await fixture.whenStable(); http.expectNone('/api/assistant/chat');
  });
  it('provider failure does not display financial success', async () => {
    const { fixture, root } = await render(); send(root);
    http.expectOne('/api/assistant/chat').flush({ code: 'ASSISTANT_PROVIDER_UNAVAILABLE' }, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable(); expect(root.textContent).toContain('Provedor indisponível'); expect(root.textContent).not.toContain('Lançamento persistido');
  });
  it('does not show a confirmation action for an expired proposal', async () => {
    const { fixture, root } = await render(); send(root);
    const expired = { ...pending, status: 'EXPIRED' }; http.expectOne('/api/assistant/chat').flush(expired);
    http.expectOne(value => value.url === '/api/assistant/history').flush({ ...page([expired]), mode: 'MOCK', providerConsentRequired: false });
    await fixture.whenStable(); expect(root.textContent).toContain('Expirado');
    expect([...root.querySelectorAll('button')].some(item => item.textContent?.includes('Confirmar lançamento'))).toBe(false);
  });

  it('synchronizes a locally pending card when history reports server-side expiry', async () => {
    const { fixture, root } = await render(); send(root); http.expectOne('/api/assistant/chat').flush(pending);
    http.expectOne(value => value.url === '/api/assistant/history').flush({ ...page([pending]), mode: 'MOCK', providerConsentRequired: false });
    await fixture.whenStable();
    const refresh = [...root.querySelectorAll('button')].find(item => item.textContent?.includes('Atualizar histórico'))!; refresh.click();
    http.expectOne(value => value.url === '/api/assistant/history').flush({ ...page([{ ...pending, status: 'EXPIRED' }]), mode: 'MOCK', providerConsentRequired: false });
    await fixture.whenStable();
    expect([...root.querySelectorAll('button')].some(item => item.textContent?.includes('Confirmar lançamento'))).toBe(false);
  });
});
