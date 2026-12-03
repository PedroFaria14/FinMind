import { Component, DestroyRef, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { Subscription } from 'rxjs';
import { AssistantApi } from '../../core/assistant/assistant-api';
import { AssistantMode, assistantProvider } from '../../core/assistant/assistant-models';
import { audioError } from '../../core/assistant/assistant-errors';
import { MAX_AUDIO_BYTES, validateWav } from '../../core/assistant/audio-models';
import { VoiceCancelled, VoiceRecorder } from '../../core/assistant/voice-recorder';

@Component({
  selector: 'app-voice-input', imports: [FormsModule, MatButtonModule], providers: [VoiceRecorder],
  template: `
    <section class="voice" aria-label="Entrada por voz">
      <h3>Voz ou arquivo WAV</h3>
      <p>Grave de 1 a 60 segundos ou envie WAV PCM16 mono a 16000 Hz, até 2.000.000 bytes. O áudio só é enviado ao clicar em Transcrever áudio.</p>
      @if (mode() === 'MOCK') { <p class="notice">Demonstração simulada: a transcrição é fixa, não reconhece o que você falou. Revise e edite antes de usar.</p> }
      @if (!available()) { <p>Transcrição indisponível neste servidor. O comando por texto continua disponível.</p> }
      @if (!recorder.available()) { <p>Gravação não suportada neste navegador. Envie um WAV ou digite a mensagem.</p> }
      <div class="actions">
        <button mat-stroked-button type="button" [disabled]="disabled() || !available() || busy() || !recorder.available()" (click)="record()">Gravar áudio</button>
        @if (recorder.recording()) { <button mat-stroked-button type="button" (click)="recorder.stop()">Parar gravação</button> }
      </div>
      <label class="upload">Enviar arquivo WAV<input type="file" accept=".wav,audio/wav,audio/x-wav" [disabled]="disabled() || !available() || busy()" (change)="upload($event)" /></label>
      <p role="status">{{ recorder.recording() ? 'Gravando áudio. Clique em Parar gravação; limite automático de 60 segundos.' : status() }}</p>
      @if (wav()) {
        @if (mode() !== 'MOCK') { <label class="consent"><input type="checkbox" [ngModel]="consent()" (ngModelChange)="consent.set($event)" [disabled]="busy()" /> Autorizo o envio deste áudio ao provedor {{ provider(mode()) }} para transcrição. Pode conter dados pessoais e gerar cobrança.</label> }
        <button mat-stroked-button type="button" [disabled]="busy() || disabled()" (click)="transcribe()">Transcrever áudio</button>
      }
      @if (hasTranscript()) {
        <label class="transcript">Transcrição editável<textarea rows="3" maxlength="2000" [ngModel]="transcript()" (ngModelChange)="transcript.set($event)" [disabled]="disabled()"></textarea></label>
        <button mat-stroked-button type="button" [disabled]="disabled() || !transcript().trim()" (click)="use()">Usar transcrição na mensagem</button>
        <p>Confira o texto. Usar a transcrição não envia o comando e não confirma lançamentos.</p>
      }
      @if (busy() || wav() || transcript()) { <button mat-button type="button" (click)="cancel()">Cancelar áudio</button> }
      <p class="error" role="alert">{{ error() }}</p>
    </section>`,
  styleUrl: './voice.scss',
})
export class VoiceInput {
  protected readonly provider = assistantProvider;
  readonly available = input(false); readonly mode = input<AssistantMode>('MOCK'); readonly disabled = input(false);
  readonly textReady = output<string>(); readonly busyChange = output<boolean>();
  protected readonly recorder = inject(VoiceRecorder); private readonly api = inject(AssistantApi);
  protected readonly wav = signal<Blob | null>(null); protected readonly transcript = signal(''); protected readonly consent = signal(false);
  protected readonly hasTranscript = signal(false);
  protected readonly busy = signal(false); protected readonly status = signal(''); protected readonly error = signal('');
  private generation = 0; private request?: Subscription;
  constructor() {
    inject(DestroyRef).onDestroy(() => this.cancel());
    effect(() => { this.mode(); this.disabled(); untracked(() => this.cancel()); });
  }
  private activity(value: boolean): void { this.busy.set(value); this.busyChange.emit(value); }
  protected async record(): Promise<void> {
    if (this.disabled() || !this.available() || this.busy()) return;
    this.cancel(); const generation = this.generation; this.activity(true); this.status.set('Permita o microfone. Após falar, clique em Parar gravação; limite automático de 60 segundos.');
    try {
      const recording = await this.recorder.record(); if (generation !== this.generation) return;
      this.status.set('Convertendo a gravação localmente para WAV…'); const wav = await this.recorder.normalize(recording);
      if (generation !== this.generation) return;
      this.wav.set(wav); this.status.set('Gravação pronta; microfone liberado. Clique em Transcrever áudio quando desejar.');
    } catch (error) { if (generation === this.generation && !(error instanceof VoiceCancelled)) this.error.set('Não foi possível gravar ou converter o áudio. Verifique a permissão e grave de 1 a 60 segundos. Envie um WAV ou digite a mensagem.'); }
    finally { if (generation === this.generation) this.activity(false); }
  }
  protected async upload(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement, file = input.files?.[0]; input.value = '';
    if (!file || this.disabled() || !this.available() || this.busy()) return;
    this.cancel(); const generation = this.generation; this.activity(true);
    try {
      if (file.size > MAX_AUDIO_BYTES) throw new Error('O áudio deve ter no máximo 2.000.000 bytes.');
      validateWav(await file.arrayBuffer()); if (generation !== this.generation) return;
      this.wav.set(new Blob([file], { type: 'audio/wav' })); this.status.set('WAV pronto para transcrição. Nenhum áudio foi enviado ainda.');
    } catch { if (generation === this.generation) this.error.set('Arquivo inválido. Envie WAV PCM16 mono a 16000 Hz, de 1 a 60 segundos e até 2.000.000 bytes.'); }
    finally { if (generation === this.generation) this.activity(false); }
  }
  protected transcribe(): void {
    const wav = this.wav(); if (!wav || this.disabled() || this.busy()) return;
    this.error.set('');
    if (this.mode() !== 'MOCK' && !this.consent()) { this.error.set('Autorize o envio deste áudio ao provedor antes de transcrever.'); return; }
    const generation = this.generation, consent = this.consent(); this.consent.set(false); this.activity(true); this.status.set('Transcrevendo áudio…');
    this.request = this.api.transcribe(wav, consent, this.mode()).subscribe({
      next: text => { if (generation !== this.generation) return; this.transcript.set(text); this.hasTranscript.set(true); this.wav.set(null); this.activity(false); this.status.set('Transcrição recebida. Revise e edite o texto antes de usar na mensagem.'); },
      error: async error => { const message = await audioError(error); if (generation === this.generation) { this.error.set(message); this.activity(false); this.status.set('A transcrição falhou. Você pode tentar novamente ou digitar o comando.'); } },
    });
  }
  protected use(): void {
    const text = this.transcript().trim(); if (this.disabled() || !text || text.length > 2000) return;
    this.textReady.emit(text); this.cancel();
  }
  cancel(): void {
    this.generation++; this.request?.unsubscribe(); this.request = undefined; this.recorder.cancel();
    this.wav.set(null); this.transcript.set(''); this.hasTranscript.set(false); this.consent.set(false); this.status.set(''); this.error.set(''); this.activity(false);
  }
}
