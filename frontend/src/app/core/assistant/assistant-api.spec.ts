import { HttpClient, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AssistantApi } from './assistant-api';
import { parseAssistantHistory, parseCommand } from './assistant-models';
import { formatTotal } from '../finance/money';

const command = { commandId: '33333333-3333-4333-8333-333333333333', status: 'PENDING', intent: 'PROPOSE_EXPENSE', mode: 'MOCK',
  timeZone: 'America/Sao_Paulo', message: 'Revise e confirme.', createdAt: '2026-12-02T12:00:00Z', expiresAt: '2026-12-02T12:10:00Z',
  proposal: { walletId: '11111111-1111-4111-8111-111111111111', walletName: 'Principal', categoryId: '22222222-2222-4222-8222-222222222222',
    categoryName: 'Alimentação', type: 'EXPENSE', amount: '45.00', currency: 'BRL', referenceDate: '2026-12-02', occurredAt: '2026-12-02T03:00:00Z' } };

describe('Assistant response boundaries', () => {
  it('does not accept a confirmation without a real transaction identifier', () => {
    expect(() => parseCommand({ ...command, status: 'CONFIRMED' })).toThrow();
    expect(() => parseCommand({ ...command, status: 'PENDING', transactionId: command.commandId })).toThrow();
    expect(() => parseCommand({ ...command, proposal: undefined })).toThrow();
  });
  it('requires consistent privacy configuration before exposing the chat mode', () => {
    const history = { items: [], pagination: { page: 0, size: 20, totalItems: 0, totalPages: 0 }, mode: 'OPENAI', providerConsentRequired: false };
    expect(() => parseAssistantHistory(history)).toThrow();
    expect(parseAssistantHistory({ ...history, providerConsentRequired: true }).mode).toBe('OPENAI');
  });
  it('formats aggregates beyond the bound of an individual wallet without floating point', () => {
    expect(formatTotal('200000000000000099.98')).toBe('R$ 200.000.000.000.000.099,98');
    expect(() => formatTotal('2e17')).toThrow();
  });
});

describe('Assistant API', () => {
  let http: HttpTestingController; let api: AssistantApi;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController); api = TestBed.inject(AssistantApi);
  });
  afterEach(() => http.verify());
  it('chat is not confirmation and never sends an owner chosen by the client', () => {
    api.chat({ message: 'Gastei 45 hoje', timeZone: 'America/Sao_Paulo', providerConsent: false }).subscribe();
    const request = http.expectOne('/api/assistant/chat'); expect(request.request.body.userId).toBeUndefined(); request.flush(command);
    http.expectNone(value => value.url.endsWith('/confirm'));
  });
  it('confirmation sends no mutable financial payload and validates the command ID', () => {
    const error = vi.fn(); api.confirm(command.commandId).subscribe({ error });
    const request = http.expectOne(`/api/assistant/commands/${command.commandId}/confirm`); expect(request.request.body).toEqual({});
    request.flush({ ...command, commandId: command.proposal.walletId, status: 'CONFIRMED', transactionId: command.commandId });
    expect(error).toHaveBeenCalledOnce();
  });
});
