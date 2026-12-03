import { object, kind, money, Page, Pagination, parsePage, parseTransaction, parseWallet, Transaction, TransactionType, Wallet } from '../finance/finance-models';

export type AssistantMode = 'MOCK' | 'OPENAI' | 'GEMINI';
export function assistantProvider(mode: AssistantMode): string { return mode === 'GEMINI' ? 'Google Gemini' : mode === 'OPENAI' ? 'OpenAI' : 'simulação local'; }
export type CommandStatus = 'ANSWERED' | 'NEEDS_CLARIFICATION' | 'PENDING' | 'CONFIRMED' | 'EXPIRED';
export interface AudioCapabilities { transcriptionAvailable: boolean; speechAvailable: boolean; simulated: boolean; }
export interface Proposal {
  walletId: string; walletName: string; categoryId: string; categoryName: string; type: TransactionType;
  amount: string; currency: 'BRL'; referenceDate: string; occurredAt: string;
}
export interface Summary { total: string; count: number; currency: 'BRL'; from: string; to: string; }
export interface AssistantCommand {
  commandId: string; status: CommandStatus; intent: string; mode: AssistantMode; timeZone: string; message: string;
  createdAt: string; expiresAt?: string; transactionId?: string; proposal?: Proposal;
  data?: { balance?: Wallet; transactions?: Page<Transaction>; summary?: Summary };
  speechAvailable?: boolean;
}
export interface AssistantHistory { items: AssistantCommand[]; pagination: Pagination; mode: AssistantMode; providerConsentRequired: boolean; audio: AudioCapabilities; }
export interface ChatInput {
  message: string; timeZone: string; walletId?: string; categoryId?: string; referenceDate?: string; providerConsent: boolean;
}
function text(value: unknown, max = 1200): string {
  if (typeof value !== 'string' || value.length > max) throw new Error('Invalid assistant response'); return value;
}
function id(value: unknown): string {
  const result = text(value, 36); if (!/^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(result)) throw new Error('Invalid command ID'); return result;
}
function date(value: unknown): string {
  const result = text(value, 40); if (!/^\d{4}-\d{2}-\d{2}T/.test(result) || !Number.isFinite(Date.parse(result))) throw new Error('Invalid assistant date'); return result;
}
function mode(value: unknown): AssistantMode {
  if (value !== 'MOCK' && value !== 'OPENAI' && value !== 'GEMINI') throw new Error('Invalid assistant mode'); return value;
}
export function parseCommand(value: unknown): AssistantCommand {
  const v = object(value); const status = text(v['status']);
  if (!['ANSWERED', 'NEEDS_CLARIFICATION', 'PENDING', 'CONFIRMED', 'EXPIRED'].includes(status)) throw new Error('Invalid command status');
  const intent = text(v['intent']);
  if (!['BALANCE', 'TRANSACTIONS', 'SUMMARY', 'PROPOSE_INCOME', 'PROPOSE_EXPENSE', 'CLARIFY'].includes(intent)) throw new Error('Invalid assistant intent');
  const result: AssistantCommand = { commandId: id(v['commandId']), status: status as CommandStatus, intent, mode: mode(v['mode']),
    timeZone: text(v['timeZone'], 80), message: text(v['message']), createdAt: date(v['createdAt']) };
  if (v['expiresAt'] !== undefined) result.expiresAt = date(v['expiresAt']);
  if (v['speechAvailable'] !== undefined) {
    if (typeof v['speechAvailable'] !== 'boolean') throw new Error('Invalid speech availability');
    result.speechAvailable = v['speechAvailable'];
  }
  if (v['transactionId'] !== undefined) result.transactionId = id(v['transactionId']);
  if (v['proposal'] !== undefined) {
    const p = object(v['proposal']); const reference = text(p['referenceDate'], 10);
    if (!/^\d{4}-\d{2}-\d{2}$/.test(reference) || p['currency'] !== 'BRL') throw new Error('Invalid proposal');
    const amount = money(p['amount']); if (amount === '0.00') throw new Error('Invalid proposal amount');
    result.proposal = { walletId: id(p['walletId']), walletName: text(p['walletName'], 80), categoryId: id(p['categoryId']),
      categoryName: text(p['categoryName'], 80), type: kind(p['type']), amount, currency: 'BRL', referenceDate: reference, occurredAt: date(p['occurredAt']) };
  }
  if (['PENDING', 'CONFIRMED', 'EXPIRED'].includes(status) && (!result.proposal || !result.expiresAt)) throw new Error('Incomplete proposal');
  if (['ANSWERED', 'NEEDS_CLARIFICATION'].includes(status) && (result.proposal || result.expiresAt)) throw new Error('Unexpected proposal');
  if (status === 'CONFIRMED' && !result.transactionId) throw new Error('Unproven confirmation');
  if (status !== 'CONFIRMED' && result.transactionId) throw new Error('Unexpected transaction confirmation');
  if (v['data'] !== undefined) {
    if (status !== 'ANSWERED') throw new Error('Unexpected query data');
    const d = object(v['data']); const keys = ['balance', 'transactions', 'summary'].filter(key => d[key] !== undefined);
    if (keys.length !== 1) throw new Error('Invalid query data');
    result.data = {};
    if (d['balance'] !== undefined) result.data.balance = parseWallet(d['balance']);
    if (d['transactions'] !== undefined) result.data.transactions = parsePage(d['transactions'], parseTransaction);
    if (d['summary'] !== undefined) {
      const s = object(d['summary']); const total = text(s['total'], 39);
      if (!/^(0|[1-9][0-9]{0,35})\.[0-9]{2}$/.test(total) || typeof s['count'] !== 'number' || !Number.isSafeInteger(s['count']) || s['count'] < 0 || s['currency'] !== 'BRL') throw new Error('Invalid exact summary');
      result.data.summary = { total, count: s['count'], currency: 'BRL', from: date(s['from']), to: date(s['to']) };
    }
  }
  return result;
}
export function parseAssistantHistory(value: unknown): AssistantHistory {
  const v = object(value); const selected = mode(v['mode']);
  if (typeof v['providerConsentRequired'] !== 'boolean' || v['providerConsentRequired'] !== (selected !== 'MOCK')) throw new Error('Inconsistent assistant privacy settings');
  const audio = { transcriptionAvailable: false, speechAvailable: false, simulated: selected === 'MOCK' };
  if (v['audio'] !== undefined) {
    const a = object(v['audio']);
    if (typeof a['transcriptionAvailable'] !== 'boolean' || typeof a['speechAvailable'] !== 'boolean' || a['simulated'] !== (selected === 'MOCK')) throw new Error('Invalid audio configuration');
    audio.transcriptionAvailable = a['transcriptionAvailable']; audio.speechAvailable = a['speechAvailable'];
  }
  return { ...parsePage(value, parseCommand), mode: selected, providerConsentRequired: v['providerConsentRequired'], audio };
}
