import { formatMoney, instantFromLocal, normalizeAmount } from './money';
import { parsePage, parseWallet } from './finance-models';

describe('Exact financial values', () => {
  it('formats the full database range without floating-point conversion', () => {
    expect(formatMoney('99999999999999999.99')).toBe('R$ 99.999.999.999.999.999,99');
    expect(formatMoney('0.10')).toBe('R$ 0,10');
    expect(formatMoney('1234.56')).toBe('R$ 1.234,56');
  });
  it('normalizes positive user input without rounding or accepting exponent notation', () => {
    expect(normalizeAmount('45,1')).toBe('45.10');
    expect(normalizeAmount(' 10 ')).toBe('10.00');
    for (const value of ['0', '-1', '0.001', '1e3', '01.00', '100000000000000000.00']) expect(normalizeAmount(value)).toBeNull();
  });
  it('rejects numeric JSON monetary values and unsupported currencies', () => {
    const wallet = { id: '11111111-1111-4111-8111-111111111111', name: 'Principal', balance: '0.00', currency: 'BRL', createdAt: '2026-12-02T12:00:00Z' };
    expect(parseWallet(wallet).balance).toBe('0.00');
    expect(() => parseWallet({ ...wallet, balance: 0 })).toThrow();
    expect(() => parseWallet({ ...wallet, currency: 'USD' })).toThrow();
    expect(() => parseWallet({ ...wallet, balance: '0.001' })).toThrow();
  });
  it('validates pagination bounds and metadata consistency', () => {
    expect(() => parsePage({ items: [], pagination: { page: 0, size: 101, totalItems: 0, totalPages: 0 } }, parseWallet)).toThrow();
    expect(() => parsePage({ items: [], pagination: { page: 0, size: 20, totalItems: 40, totalPages: 1 } }, parseWallet)).toThrow();
    expect(parsePage({ items: [], pagination: { page: 0, size: 20, totalItems: 0, totalPages: 0 } }, parseWallet).items).toEqual([]);
  });
  it('converts a valid local occurrence into an explicit instant and rejects malformed dates', () => {
    expect(instantFromLocal('2026-12-01T09:00:00')).toMatch(/Z$/);
    expect(instantFromLocal('invalid')).toBeNull();
    expect(instantFromLocal('0000-01-01T00:00')).toBeNull();
  });
});
