/** No Number/parseFloat conversion: grouping and cents remain exact up to NUMERIC(19,2). */
export function formatMoney(value: string): string {
  if (!/^(0|[1-9][0-9]{0,16})\.[0-9]{2}$/.test(value)) throw new Error('Invalid BRL value');
  const [whole, cents] = value.split('.');
  return `R$ ${whole!.replace(/\B(?=(\d{3})+(?!\d))/g, '.')},${cents}`;
}

/** Exact aggregates can exceed the bound of a single balance/transaction. */
export function formatTotal(value: string): string {
  if (!/^(0|[1-9][0-9]{0,35})\.[0-9]{2}$/.test(value)) throw new Error('Invalid BRL aggregate');
  const [whole, cents] = value.split('.');
  return `R$ ${whole!.replace(/\B(?=(\d{3})+(?!\d))/g, '.')},${cents}`;
}

export function normalizeAmount(raw: string): string | null {
  const value = raw.trim();
  if (value.length > 20 || !/^(0|[1-9][0-9]{0,16})([.,][0-9]{1,2})?$/.test(value)) return null;
  const [whole, cents = ''] = value.replace(',', '.').split('.');
  const result = `${whole}.${cents.padEnd(2, '0')}`;
  return result === '0.00' ? null : result;
}

export function localDateTime(): string {
  const now = new Date();
  return new Date(now.getTime() - now.getTimezoneOffset() * 60_000).toISOString().slice(0, 19);
}

export function instantFromLocal(value: string): string | null {
  if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2})?$/.test(value)) return null;
  const parsed = new Date(value);
  return Number.isFinite(parsed.getTime()) && parsed.getFullYear() >= 1 && parsed.getFullYear() <= 9999
    ? parsed.toISOString() : null;
}
