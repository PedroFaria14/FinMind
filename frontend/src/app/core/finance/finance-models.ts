export type TransactionType = 'INCOME' | 'EXPENSE';
export interface Wallet { id: string; name: string; balance: string; currency: 'BRL'; createdAt: string; }
export interface Category { id: string; name: string; type: TransactionType; createdAt: string; }
export interface Transaction {
  id: string; walletId: string; walletName: string; categoryId: string; categoryName: string;
  type: TransactionType; amount: string; currency: 'BRL'; occurredAt: string; description: string; createdAt: string;
}
export interface TransactionInput {
  walletId: string; categoryId: string; type: TransactionType; amount: string; occurredAt: string; description: string;
}
export interface Pagination { page: number; size: number; totalItems: number; totalPages: number; }
export interface Page<T> { items: T[]; pagination: Pagination; }
export interface StatementFilter { walletId?: string; categoryId?: string; type?: TransactionType; from?: string; to?: string; }

export function object(value: unknown): Record<string, unknown> {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) throw new Error('Invalid financial response');
  return value as Record<string, unknown>;
}
function text(value: unknown, max: number): string {
  if (typeof value !== 'string' || value.length > max) throw new Error('Invalid financial text');
  return value;
}
function id(value: unknown): string {
  const result = text(value, 36);
  if (!/^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(result)) throw new Error('Invalid financial identifier');
  return result;
}
function date(value: unknown): string {
  const result = text(value, 40);
  if (!/^\d{4}-\d{2}-\d{2}T/.test(result) || !Number.isFinite(Date.parse(result))) throw new Error('Invalid financial date');
  return result;
}
export function kind(value: unknown): TransactionType {
  if (value !== 'INCOME' && value !== 'EXPENSE') throw new Error('Invalid transaction type');
  return value;
}
export function money(value: unknown): string {
  const result = text(value, 20);
  if (!/^(0|[1-9][0-9]{0,16})\.[0-9]{2}$/.test(result)) throw new Error('Invalid decimal response');
  return result;
}
function currency(value: unknown): 'BRL' {
  if (value !== 'BRL') throw new Error('Unsupported currency');
  return value;
}
export function parseWallet(value: unknown): Wallet {
  const v = object(value);
  return { id: id(v['id']), name: text(v['name'], 80), balance: money(v['balance']),
    currency: currency(v['currency']), createdAt: date(v['createdAt']) };
}
export function parseCategory(value: unknown): Category {
  const v = object(value);
  return { id: id(v['id']), name: text(v['name'], 80), type: kind(v['type']), createdAt: date(v['createdAt']) };
}
export function parseTransaction(value: unknown): Transaction {
  const v = object(value);
  const amount = money(v['amount']);
  if (amount === '0.00') throw new Error('Invalid zero transaction');
  return { id: id(v['id']), walletId: id(v['walletId']), walletName: text(v['walletName'], 80),
    categoryId: id(v['categoryId']), categoryName: text(v['categoryName'], 80), type: kind(v['type']), amount,
    currency: currency(v['currency']), occurredAt: date(v['occurredAt']), description: text(v['description'], 280),
    createdAt: date(v['createdAt']) };
}
export function parsePage<T>(value: unknown, parse: (item: unknown) => T): Page<T> {
  const v = object(value); const p = object(v['pagination']);
  const numbers = ['page', 'size', 'totalItems', 'totalPages'].map(key => p[key]);
  if (!numbers.every(n => typeof n === 'number' && Number.isSafeInteger(n) && n >= 0)) throw new Error('Invalid pagination');
  const [page, size, totalItems, totalPages] = numbers as number[];
  if (page! > 1_000_000 || size! < 1 || size! > 100 || totalPages !== Math.ceil(totalItems! / size!) ||
      !Array.isArray(v['items']) || v['items'].length > size!) throw new Error('Invalid financial page');
  return { items: v['items'].map(parse), pagination: { page: page!, size: size!, totalItems: totalItems!, totalPages: totalPages! } };
}
