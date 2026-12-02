import { expect, type Page, type APIRequestContext } from '@playwright/test';
import { randomBytes, randomUUID } from 'node:crypto';

export function credentials() { return { email: `e2e-${randomUUID()}@example.com`, password: randomBytes(20).toString('hex') }; }
export async function json(request: APIRequestContext, route: string, token?: string, body?: unknown, key?: string) {
  const response = await request.fetch(route, { method: body ? 'POST' : 'GET', data: body,
    headers: { ...(token ? { Authorization: `Bearer ${token}` } : {}), ...(key ? { 'Idempotency-Key': key } : {}) } });
  expect(response.status(), `HTTP status for ${route}`).toBe(body && !route.includes('/assistant/') && !route.includes('/login') ? 201 : 200);
  return response.json();
}
export async function register(request: APIRequestContext) {
  const user = credentials(); await json(request, '/api/auth/register', undefined, user); return user;
}
export async function login(page: Page, user: ReturnType<typeof credentials>) {
  await page.goto('/assistant'); await expect(page).toHaveURL(/\/login$/);
  await page.getByRole('heading', { name: 'Entre na sua conta', exact: true }).waitFor();
  await page.getByLabel('E-mail', { exact: true }).fill(user.email); await page.getByLabel('Senha', { exact: true }).fill(user.password);
  const wait = page.waitForResponse(response => response.url().endsWith('/api/auth/login'));
  await page.getByRole('button', { name: 'Entrar', exact: true }).click(); const response = await wait; expect(response.status()).toBe(200);
  const token = (await response.json()).accessToken as string; await expect(page).toHaveURL(/\/account$/); return token;
}
export async function seed(request: APIRequestContext, token: string) {
  const wallet = await json(request, '/api/wallets', token, { name: 'Principal fictícia' });
  const income = await json(request, '/api/categories', token, { name: 'Receita', type: 'INCOME' });
  const expense = await json(request, '/api/categories', token, { name: 'Alimentação', type: 'EXPENSE' });
  await json(request, '/api/transactions', token, { walletId: wallet.id, categoryId: income.id, type: 'INCOME', amount: '100.00', occurredAt: new Date().toISOString(), description: 'Fixture E2E' }, randomUUID());
  return { wallet, income, expense };
}
export async function assistant(page: Page, fixture: Awaited<ReturnType<typeof seed>>) {
  await page.getByRole('link', { name: 'Assistente', exact: true }).click();
  await expect(page.getByText('Modo simulado: interpreta', { exact: false })).toBeVisible();
  await page.getByLabel('Carteira do assistente (opcional)', { exact: true }).selectOption(fixture.wallet.id);
  await page.getByLabel('Categoria do assistente (opcional)', { exact: true }).selectOption(fixture.expense.id);
}
export async function chat(page: Page, text: string) {
  await page.getByLabel('Mensagem', { exact: true }).fill(text);
  const wait = page.waitForResponse(response => response.url().endsWith('/api/assistant/chat'));
  await page.getByRole('button', { name: 'Enviar comando', exact: true }).click(); const response = await wait; expect(response.status()).toBe(200);
  return response.json();
}
export async function play(page: Page, commandId: string) {
  const card = page.locator(`[data-command-id="${commandId}"]`).first();
  await card.getByRole('button', { name: 'Gerar áudio da resposta', exact: true }).click(); const audio = card.locator('audio');
  await expect(audio).toBeVisible(); await expect.poll(() => audio.evaluate(element => element.readyState)).toBeGreaterThanOrEqual(2);
  expect(await audio.evaluate(element => element.paused && !element.autoplay && element.controls && element.duration > 1)).toBe(true);
  await audio.evaluate(element => element.play()); await expect.poll(() => audio.evaluate(element => element.currentTime)).toBeGreaterThan(0);
  await audio.evaluate(element => element.pause()); return card;
}
export async function instrument(page: Page) {
  await page.addInitScript(() => {
    const state = window as unknown as { e2eTracks: MediaStreamTrack[]; e2eUrls: Set<string> }; state.e2eTracks = []; state.e2eUrls = new Set();
    const capture = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);
    navigator.mediaDevices.getUserMedia = async options => { const stream = await capture(options); state.e2eTracks.push(...stream.getTracks()); return stream; };
    const create = URL.createObjectURL.bind(URL), revoke = URL.revokeObjectURL.bind(URL);
    URL.createObjectURL = blob => { const url = create(blob); state.e2eUrls.add(url); return url; };
    URL.revokeObjectURL = url => { state.e2eUrls.delete(url); revoke(url); };
  });
}
