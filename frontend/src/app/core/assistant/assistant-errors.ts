import { HttpErrorResponse } from '@angular/common/http';
import { financeError } from '../finance/finance-errors';

const messages: Record<string, string> = {
  ASSISTANT_COMMAND_NOT_FOUND: 'Comando não encontrado.',
  ASSISTANT_COMMAND_EXPIRED: 'A proposta expirou. Envie um novo comando.',
  ASSISTANT_COMMAND_NOT_CONFIRMABLE: 'Este comando não pode ser confirmado.',
  ASSISTANT_PROVIDER_UNAVAILABLE: 'Provedor indisponível. O texto continua disponível; falha de áudio não desfaz uma confirmação anterior.',
  ASSISTANT_INVALID_RESPONSE: 'Resposta inválida do provedor. Confira o texto e o histórico; uma confirmação anterior permanece válida.',
  ASSISTANT_AUDIO_TOO_LARGE: 'O áudio deve ter no máximo 60 segundos e 2.000.000 bytes.',
  ASSISTANT_AUDIO_UNSUPPORTED: 'Envie WAV PCM16 mono a 16000 Hz. Você também pode digitar a mensagem.',
  ASSISTANT_SPEECH_NOT_FOUND: 'Resposta de voz expirada ou indisponível. O texto e os lançamentos continuam disponíveis.',
  ASSISTANT_RATE_LIMITED: 'Limite do assistente atingido. Aguarde antes de tentar novamente.',
  ASSISTANT_DATABASE_UNAVAILABLE: 'Serviço indisponível. Atualize o histórico antes de repetir uma confirmação.',
};
export function assistantError(error: unknown): string {
  if (error instanceof HttpErrorResponse && typeof error.error === 'object' && error.error !== null) {
    const body: unknown = error.error;
    if (typeof body === 'object' && body !== null && 'code' in body && typeof body.code === 'string' && Object.hasOwn(messages, body.code)) return messages[body.code]!;
  }
  return financeError(error).message;
}

/** Blob failures from a binary HTTP request still use only our allowlisted messages. */
export async function audioError(error: unknown): Promise<string> {
  if (error instanceof HttpErrorResponse && error.error instanceof Blob && error.error.size <= 16000) {
    try {
      const body: unknown = JSON.parse(await error.error.text());
      return assistantError(new HttpErrorResponse({ error: body, status: error.status, headers: error.headers }));
    } catch { /* Never present raw provider/HTML error bodies. */ }
  }
  return assistantError(error);
}
