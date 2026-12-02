import { HttpErrorResponse } from '@angular/common/http';
import { FormGroup } from '@angular/forms';
import { authErrorDisplay } from '../auth/auth-errors';

const messages: Record<string, string> = {
  WALLET_NOT_FOUND: 'Carteira não encontrada. Atualize a seleção.',
  CATEGORY_NOT_FOUND: 'Categoria não encontrada. Atualize a seleção.',
  TRANSACTION_NOT_FOUND: 'Lançamento não encontrado.',
  WALLET_INSUFFICIENT_FUNDS: 'A carteira não tem saldo suficiente para esta despesa.',
  WALLET_BALANCE_LIMIT_EXCEEDED: 'O saldo resultante ultrapassa o limite permitido.',
  TX_IDEMPOTENCY_CONFLICT: 'Esta operação já foi confirmada com dados diferentes. Consulte o extrato antes de criar outra.',
  FINANCE_DATABASE_UNAVAILABLE: 'Serviço financeiro indisponível. Reenvie sem alterar os dados para reutilizar a mesma chave.',
};

export function financeError(error: unknown): { message: string; fields: Record<string, string> } {
  const result = { message: authErrorDisplay(error).message, fields: {} as Record<string, string> };
  if (!(error instanceof HttpErrorResponse)) return result;
  const body: unknown = error.error;
  if (typeof body !== 'object' || body === null || !('code' in body) || typeof body.code !== 'string') return result;
  if (Object.hasOwn(messages, body.code)) result.message = messages[body.code]!;
  if (body.code !== 'VALIDATION_ERROR' || !('details' in body) || !Array.isArray(body.details)) return result;
  const allowed = ['name', 'type', 'walletId', 'categoryId', 'amount', 'occurredAt', 'description', 'from', 'to', 'page', 'size', 'Idempotency-Key'];
  for (const item of body.details.slice(0, 15) as unknown[]) {
    if (typeof item === 'object' && item !== null && 'field' in item && 'message' in item &&
        typeof item.field === 'string' && allowed.includes(item.field) && typeof item.message === 'string' && item.message.length <= 256) {
      result.fields[item.field] = item.message;
    }
  }
  return result;
}

export function applyFields(form: FormGroup, fields: Record<string, string>): void {
  for (const [name, message] of Object.entries(fields)) {
    const control = form.controls[name];
    if (control) { control.setErrors({ ...control.errors, server: message }); control.markAsTouched(); }
  }
}
