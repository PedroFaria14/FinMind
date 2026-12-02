import { test, expect } from '@playwright/test';
import { assistant, chat, credentials, instrument, json, login, play, register, seed } from './helpers';

test.beforeEach(async ({ context, baseURL }) => {
  // All app traffic stays local, including on failures. No cloud provider is contacted.
  await context.route('**/*', route => new URL(route.request().url()).origin === baseURL ? route.continue() : route.abort());
});
test.afterEach(async ({ page }) => { expect((await page.pageErrors()).map(error => error.message)).toEqual([]); });

test('cadastro/login e despesa manual mantêm valor exato e um único lançamento', async ({ page, request }) => {
  const user = credentials(); await page.goto('/register'); await page.getByRole('heading', { name: 'Crie sua conta', exact: true }).waitFor();
  await page.getByLabel('E-mail', { exact: true }).fill(user.email); await page.getByLabel('Senha', { exact: true }).fill(user.password);
  await page.getByLabel('Confirme a senha', { exact: true }).fill(user.password); await page.getByRole('button', { name: 'Criar conta', exact: true }).click();
  await expect(page).toHaveURL(/\/login\?registered=1$/); const token = await login(page, user); const fixture = await seed(request, token);
  await page.getByRole('link', { name: 'Extrato', exact: true }).click(); await page.getByLabel('Carteira do lançamento', { exact: true }).selectOption(fixture.wallet.id);
  await page.getByLabel('Categoria do lançamento', { exact: true }).selectOption(fixture.expense.id); await page.getByLabel('Valor em reais', { exact: true }).fill('12,34');
  const wait = page.waitForResponse(response => new URL(response.url()).pathname === '/api/transactions' && response.request().method() === 'POST');
  await page.getByRole('button', { name: 'Registrar lançamento', exact: true }).click(); const response = await wait; expect(response.status()).toBe(201);
  expect(response.request().headers()['idempotency-key']).toMatch(/^[a-f0-9-]{36}$/i);
  await expect(page.getByText('− R$ 12,34', { exact: true })).toBeVisible();
  expect((await json(request, `/api/wallets/${fixture.wallet.id}`, token)).balance).toBe('87.66');
  expect((await json(request, '/api/transactions', token)).pagination.totalItems).toBe(2);
  await page.reload(); await expect(page).toHaveURL(/\/login$/); // memory-only session
});

test('voz MOCK exige revisão e confirmação, reproduz MP3 e preserva confirmação após falha TTS', async ({ page, request }) => {
  const user = await register(request), token = await login(page, user), fixture = await seed(request, token); await assistant(page, fixture);
  const errors: string[] = []; page.on('pageerror', error => errors.push(error.message));
  const voice = page.getByRole('region', { name: 'Entrada por voz', exact: true });
  await voice.getByRole('button', { name: 'Gravar áudio', exact: true }).focus(); await page.keyboard.press('Enter');
  await expect(voice.getByRole('button', { name: 'Parar gravação', exact: true })).toBeVisible();
  await page.waitForTimeout(1300); // real encoder needs >=1 second of samples; this is not a readiness wait
  await voice.getByRole('button', { name: 'Parar gravação', exact: true }).click(); await expect(voice.getByText('Gravação pronta;', { exact: false })).toBeVisible();
  const wait = page.waitForResponse(response => response.url().endsWith('/api/assistant/transcriptions'));
  await voice.getByRole('button', { name: 'Transcrever áudio', exact: true }).click(); const transcription = await wait; expect(transcription.status()).toBe(200);
  const wire = transcription.request().postDataBuffer()!, riff = wire.indexOf(Buffer.from('RIFF')); expect(riff).toBeGreaterThanOrEqual(0); expect(wire.readUInt32LE(riff + 24)).toBe(16000);
  expect(wire.readUInt16LE(riff + 22)).toBe(1); expect(wire.readUInt16LE(riff + 34)).toBe(16);
  await voice.getByLabel('Transcrição editável', { exact: true }).fill('Gastei 12 reais com Alimentação hoje'); await voice.getByRole('button', { name: 'Usar transcrição na mensagem', exact: true }).click();
  await expect(page.getByLabel('Mensagem', { exact: true })).toHaveValue('Gastei 12 reais com Alimentação hoje');
  expect((await json(request, '/api/assistant/history', token)).items).toHaveLength(0);
  const command = await chat(page, 'Gastei 12 reais com Alimentação hoje'); expect(command.status).toBe('PENDING'); expect(command.proposal.amount).toBe('12.00');
  expect((await json(request, `/api/wallets/${fixture.wallet.id}`, token)).balance).toBe('100.00');
  const card = page.locator(`[data-command-id="${command.commandId}"]`).first();
  let confirmations = 0; page.on('request', req => { if (req.url().endsWith('/confirm')) confirmations++; });
  const confirmation = page.waitForResponse(response => response.url().endsWith(`/commands/${command.commandId}/confirm`));
  await card.getByRole('button', { name: 'Confirmar lançamento', exact: true }).click(); const confirmed = await (await confirmation).json(); expect(confirmed.transactionId).toBeTruthy();
  await expect(card.getByText('Lançamento persistido:', { exact: false })).toBeVisible(); await play(page, command.commandId);
  await card.getByRole('button', { name: 'Descartar áudio', exact: true }).click();
  await page.route('**/api/assistant/speech', route => route.fulfill({ status: 503, contentType: 'application/problem+json', body: '{"code":"ASSISTANT_PROVIDER_UNAVAILABLE"}' }), { times: 1 });
  await card.getByRole('button', { name: 'Gerar áudio da resposta', exact: true }).click(); await expect(card.getByText('falha de áudio não desfaz', { exact: false })).toBeVisible();
  expect(confirmations).toBe(1); expect((await json(request, `/api/wallets/${fixture.wallet.id}`, token)).balance).toBe('88.00');
  const replay = await json(request, `/api/assistant/commands/${command.commandId}/confirm`, token, {}); expect(replay.transactionId).toBe(confirmed.transactionId);
  expect((await json(request, '/api/transactions', token)).pagination.totalItems).toBe(2); expect(errors).toEqual([]);
});

test('outro usuário não vê comandos e WAV falso é rejeitado antes do upload', async ({ page, request }) => {
  const first = await register(request); const tokenA = (await json(request, '/api/auth/login', undefined, first)).accessToken;
  const fixture = await seed(request, tokenA);
  const command = await json(request, '/api/assistant/chat', tokenA, { message: 'Saldo', timeZone: 'UTC', walletId: fixture.wallet.id });
  const second = await register(request), tokenB = await login(page, second); await page.getByRole('link', { name: 'Assistente', exact: true }).click();
  await expect(page.getByText('Nenhum comando registrado.', { exact: true })).toBeVisible();
  for (const id of [command.commandId, '11111111-1111-4111-8111-111111111111']) {
    const response = await request.post('/api/assistant/speech', { headers: { Authorization: `Bearer ${tokenB}` }, data: { commandId: id } });
    expect(response.status()).toBe(404); expect((await response.json()).code).toBe('ASSISTANT_SPEECH_NOT_FOUND');
  }
  let uploads = 0; page.on('request', req => { if (req.url().endsWith('/api/assistant/transcriptions')) uploads++; });
  const voice = page.getByRole('region', { name: 'Entrada por voz', exact: true });
  await voice.getByLabel('Enviar arquivo WAV', { exact: false }).setInputFiles({ name: 'fake.wav', mimeType: 'audio/wav', buffer: Buffer.from('not a WAV') });
  await expect(voice.getByText('Arquivo inválido.', { exact: false })).toBeVisible(); expect(uploads).toBe(0);
});

test('navegação/logout liberam microfone e URLs e layout suporta 320px e texto a 200%', async ({ page, request }) => {
  await instrument(page); const user = await register(request), token = await login(page, user), fixture = await seed(request, token); await assistant(page, fixture);
  const command = await chat(page, 'Qual meu saldo?'); await play(page, command.commandId);
  for (const width of [1440, 390, 320]) {
    await page.setViewportSize({ width, height: 1000 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  }
  await page.evaluate(() => document.documentElement.style.fontSize = '200%'); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.evaluate(() => document.documentElement.style.removeProperty('font-size'));
  for (const leave of ['route', 'logout']) {
    const voice = page.getByRole('region', { name: 'Entrada por voz', exact: true }); await voice.getByRole('button', { name: 'Gravar áudio', exact: true }).click();
    await expect(voice.getByRole('button', { name: 'Parar gravação', exact: true })).toBeVisible();
    if (leave === 'route') { await page.getByRole('link', { name: 'Extrato', exact: true }).first().click(); await expect(page).toHaveURL(/\/transactions$/); }
    else { await page.getByRole('button', { name: 'Sair', exact: true }).click(); await expect(page).toHaveURL(/\/login$/); }
    await expect.poll(() => page.evaluate(() => { const state = window as unknown as { e2eTracks: MediaStreamTrack[]; e2eUrls: Set<string> }; return state.e2eTracks.every(track => track.readyState === 'ended') && state.e2eUrls.size === 0; })).toBe(true);
    if (leave === 'route') { await page.getByRole('link', { name: 'Assistente', exact: true }).click(); await play(page, command.commandId); }
  }
  expect(await page.evaluate(() => Object.keys(localStorage).length + Object.keys(sessionStorage).length)).toBe(0);
});
