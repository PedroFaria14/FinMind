import { inject, Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { map, timeout } from 'rxjs';
import { AssistantMode, ChatInput, parseAssistantHistory, parseCommand } from './assistant-models';
import { parseTranscript, parseSpeech } from './audio-models';

@Injectable({ providedIn: 'root' })
export class AssistantApi {
  private readonly http = inject(HttpClient);
  history(page = 0) {
    return this.http.get<unknown>('/api/assistant/history', { params: { page, size: 20 } }).pipe(timeout(15000), map(parseAssistantHistory));
  }
  chat(input: ChatInput) {
    return this.http.post<unknown>('/api/assistant/chat', input).pipe(timeout(30000), map(parseCommand));
  }
  confirm(id: string) {
    return this.http.post<unknown>(`/api/assistant/commands/${encodeURIComponent(id)}/confirm`, {}).pipe(timeout(15000), map(value => {
      const result = parseCommand(value);
      if (result.commandId !== id || result.status !== 'CONFIRMED' || !result.transactionId) throw new Error('Confirmation not proven by server');
      return result;
    }));
  }
  transcribe(wav: Blob, consent: boolean, mode: AssistantMode) {
    const form = new FormData(); form.append('audio', wav, 'recording.wav'); form.append('providerConsent', String(consent));
    return this.http.post<unknown>('/api/assistant/transcriptions', form).pipe(timeout(30000), map(value => parseTranscript(value, mode)));
  }
  speech(commandId: string, consent: boolean, mode: AssistantMode) {
    return this.http.post('/api/assistant/speech', { commandId, providerConsent: consent }, { observe: 'response', responseType: 'blob' })
      .pipe(timeout(30000), map(response => parseSpeech(response, mode)));
  }
}
