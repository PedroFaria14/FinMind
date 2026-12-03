import { Component, DestroyRef, ElementRef, effect, inject, input, signal, untracked, ViewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { Subscription } from 'rxjs';
import { AssistantApi } from '../../core/assistant/assistant-api';
import { AssistantCommand, assistantProvider } from '../../core/assistant/assistant-models';
import { validateSynthesizedWav } from '../../core/assistant/audio-models';
import { audioError } from '../../core/assistant/assistant-errors';

@Component({
  selector: 'app-speech-player', imports: [FormsModule, MatButtonModule],
  template: `
    @if (command().speechAvailable && command().status !== 'EXPIRED') {
      <section class="voice" aria-label="Resposta em áudio">
        <h3>Resposta em áudio</h3>
        <p>{{ command().mode === 'MOCK' ? 'MP3 de demonstração fixo, em inglês. Não é a leitura dos valores ou da resposta deste cartão.' : 'Lê apenas a mensagem textual do backend, não os detalhes financeiros do cartão. Texto enviado ao provedor ' + provider(command().mode) + ' pode gerar cobrança.' }}</p>
        @if (command().mode !== 'MOCK' && !url()) { <label class="consent"><input type="checkbox" [ngModel]="consent()" (ngModelChange)="consent.set($event)" [disabled]="loading() || disabled()" /> Autorizo o envio desta mensagem de resposta ao provedor {{ provider(command().mode) }} para gerar voz.</label> }
        @if (!url()) { <button mat-stroked-button type="button" [disabled]="loading() || disabled()" (click)="generate()">{{ loading() ? 'Gerando áudio…' : 'Gerar áudio da resposta' }}</button> }
        @if (url(); as source) { <audio #player controls preload="metadata" [src]="source" aria-label="Reproduzir resposta em áudio" (error)="decodeFailed()">Use o texto do cartão se a reprodução não for suportada.</audio> }
        @if (loading() || url()) { <button mat-button type="button" (click)="reset()">Descartar áudio</button> }
        <p role="status">{{ loading() ? 'Aguardando resposta de voz. O texto continua disponível.' : url() ? 'Áudio pronto. Use os controles para reproduzir, sem início automático.' : '' }}</p>
        <p class="error" role="alert">{{ error() }}</p>
      </section>
    }`, styleUrl: './voice.scss',
})
export class SpeechPlayer {
  protected readonly provider = assistantProvider;
  readonly command = input.required<AssistantCommand>(); readonly disabled = input(false);
  @ViewChild('player') private player?: ElementRef<HTMLAudioElement>;
  private readonly api = inject(AssistantApi); private request?: Subscription; private generation = 0;
  protected readonly loading = signal(false); protected readonly consent = signal(false); protected readonly url = signal(''); protected readonly error = signal('');
  constructor() {
    inject(DestroyRef).onDestroy(() => this.reset());
    effect(() => { this.command(); this.disabled(); untracked(() => this.reset()); });
  }
  protected generate(): void {
    if (this.disabled() || this.loading() || !this.command().speechAvailable || this.command().status === 'EXPIRED') return;
    this.error.set('');
    if (this.command().mode !== 'MOCK' && !this.consent()) { this.error.set('Autorize separadamente o envio desta resposta para gerar voz.'); return; }
    const generation = this.generation, consent = this.consent(); this.consent.set(false); this.loading.set(true);
    this.request = this.api.speech(this.command().commandId, consent, this.command().mode).subscribe({
      next: async blob => {
        if (generation !== this.generation) return;
        try {
          if (blob.type.split(';')[0] === 'audio/wav') validateSynthesizedWav(await blob.arrayBuffer());
          if (generation !== this.generation) return;
          this.url.set(URL.createObjectURL(blob)); this.loading.set(false);
        } catch { if (generation === this.generation) this.decodeFailed(); }
      },
      error: async error => { const message = await audioError(error); if (generation === this.generation) { this.error.set(message); this.loading.set(false); } },
    });
  }
  protected decodeFailed(): void { this.reset(); this.error.set('Não foi possível reproduzir o áudio neste navegador. O texto e uma confirmação anterior continuam válidos.'); }
  reset(): void {
    this.generation++; this.request?.unsubscribe(); this.request = undefined;
    const element = this.player?.nativeElement;
    if (element) { element.pause(); element.removeAttribute('src'); element.load(); }
    const url = this.url(); if (url) URL.revokeObjectURL(url);
    this.url.set(''); this.loading.set(false); this.consent.set(false); this.error.set('');
  }
}
