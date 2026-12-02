import { HttpErrorResponse } from '@angular/common/http';

export interface AuthErrorDisplay {
  message: string;
  fields: Partial<Record<'email' | 'password', string>>;
}

const messages: Record<string, string> = {
  USER_EMAIL_ALREADY_EXISTS: 'Este e-mail já está cadastrado. Entre na sua conta.',
  AUTH_INVALID_CREDENTIALS: 'E-mail ou senha inválidos.',
  AUTH_UNAUTHENTICATED: 'Entre novamente. Sua sessão pode ter expirado.',
  AUTH_FORBIDDEN: 'Você não tem permissão para acessar este recurso.',
  AUTH_RATE_LIMITED: 'Muitas tentativas. Aguarde antes de tentar novamente.',
  AUTH_DATABASE_UNAVAILABLE: 'O serviço de autenticação está temporariamente indisponível.',
  VALIDATION_ERROR: 'Confira os campos informados.',
};

export function authErrorDisplay(error: unknown): AuthErrorDisplay {
  const result: AuthErrorDisplay = { message: 'Não foi possível concluir. Verifique a conexão e tente novamente.', fields: {} };
  if (!(error instanceof HttpErrorResponse)) return result;
  const body: unknown = error.error;
  if (typeof body !== 'object' || body === null || !('code' in body) || typeof body.code !== 'string') return result;
  result.message = Object.hasOwn(messages, body.code) ? messages[body.code]! : result.message;
  if (body.code !== 'VALIDATION_ERROR' || !('details' in body) || !Array.isArray(body.details)) return result;
  for (const detail of body.details.slice(0, 10) as unknown[]) {
    if (typeof detail !== 'object' || detail === null || !('field' in detail) || !('message' in detail)) continue;
    if ((detail.field === 'email' || detail.field === 'password') && typeof detail.message === 'string' && detail.message.length <= 256) {
      result.fields[detail.field] = detail.message;
    }
  }
  return result;
}
