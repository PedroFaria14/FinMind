import { Component, DestroyRef, ElementRef, inject, signal, ViewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, FormGroupDirective, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { finalize, Subscription } from 'rxjs';
import { AssistantApi } from '../../core/assistant/assistant-api';
import { AssistantCommand, AssistantHistory, ChatInput, assistantProvider } from '../../core/assistant/assistant-models';
import { assistantError } from '../../core/assistant/assistant-errors';
import { PageControls } from '../../shared/page-controls/page-controls';
import { ResourcePicker } from '../../shared/resource-picker/resource-picker';
import { AssistantCard } from './assistant-card';
import { VoiceInput } from './voice-input';

@Component({
  selector: 'app-assistant', imports: [ReactiveFormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, PageControls, ResourcePicker, AssistantCard, VoiceInput],
  templateUrl: './assistant.html', styleUrl: './assistant.scss',
})
export class Assistant {
  protected readonly provider = assistantProvider;
  @ViewChild(FormGroupDirective) private formDirective?: FormGroupDirective;
  @ViewChild('messageInput') private messageInput?: ElementRef<HTMLTextAreaElement>;
  protected readonly voiceBusy = signal(false); protected readonly transcriptNotice = signal('');
  private readonly api = inject(AssistantApi); private readonly destroyRef = inject(DestroyRef); private historyRequest?: Subscription;
  protected readonly history = signal<AssistantHistory | null>(null); protected readonly historyLoading = signal(false);
  protected readonly historyError = signal(''); protected readonly pending = signal(false); protected readonly error = signal('');
  protected readonly confirming = signal<ReadonlySet<string>>(new Set()); protected readonly refreshWallets = signal(0);
  protected readonly replies = signal<{ text: string; command: AssistantCommand }[]>([]);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    message: ['', [Validators.required, Validators.maxLength(2000)]], timeZone: [Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC', Validators.required],
    walletId: [''], categoryId: [''], referenceDate: [''], providerConsent: [false],
  });
  constructor() { this.loadHistory(0); }

  protected loadHistory(page: number): void {
    this.historyRequest?.unsubscribe(); this.historyLoading.set(true); this.historyError.set('');
    this.historyRequest = this.api.history(page).pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.historyLoading.set(false))).subscribe({
      next: value => {
        if (this.history() && this.history()!.mode !== value.mode) this.form.controls.providerConsent.setValue(false);
        this.history.set(value);
        this.replies.update(items => items.map(item => {
          const current = value.items.find(command => command.commandId === item.command.commandId);
          if (current && (current.status !== item.command.status || current.speechAvailable !== item.command.speechAvailable)) return { ...item, command: current };
          return item.command.mode !== value.mode ? { ...item, command: { ...item.command, speechAvailable: false } } : item;
        }));
      }, error: (error: unknown) => this.historyError.set(assistantError(error)),
    });
  }
  protected send(): void {
    if (this.pending() || this.voiceBusy() || !this.history()) return;
    this.transcriptNotice.set('');
    this.error.set(''); this.form.controls.message.setValue(this.form.controls.message.value.trim());
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    const values = this.form.getRawValue();
    if (this.history()!.providerConsentRequired && !values.providerConsent) { this.error.set('Autorize o envio desta mensagem ao provedor externo antes de continuar.'); return; }
    const input: ChatInput = { message: values.message, timeZone: values.timeZone, walletId: values.walletId || undefined,
      categoryId: values.categoryId || undefined, referenceDate: values.referenceDate || undefined, providerConsent: values.providerConsent };
    this.pending.set(true);
    this.api.chat(input).pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.pending.set(false))).subscribe({
      next: command => {
        this.replies.update(items => [...items, { text: values.message, command }].slice(-20));
        this.formDirective?.resetForm({ ...values, message: '', providerConsent: false }); this.loadHistory(0);
      }, error: (error: unknown) => this.error.set(assistantError(error)),
    });
  }
  protected applyTranscript(text: string): void {
    this.form.controls.message.setValue(text); this.form.controls.providerConsent.setValue(false);
    this.transcriptNotice.set('Transcrição copiada. Revise a mensagem e clique em Enviar comando. Nenhum lançamento foi confirmado.');
    this.messageInput?.nativeElement.focus();
  }
  protected confirm(id: string): void {
    if (this.confirming().has(id)) return;
    this.error.set(''); this.confirming.update(ids => new Set([...ids, id]));
    this.api.confirm(id).pipe(takeUntilDestroyed(this.destroyRef), finalize(() => {
      this.confirming.update(ids => { const next = new Set(ids); next.delete(id); return next; });
    })).subscribe({
      next: command => {
        this.replies.update(items => items.map(item => item.command.commandId === id ? { ...item, command } : item));
        this.history.update(value => value ? { ...value, items: value.items.map(item => item.commandId === id ? command : item) } : value);
        this.refreshWallets.update(value => value + 1); this.loadHistory(this.history()?.pagination.page || 0);
      }, error: (error: unknown) => { this.error.set(assistantError(error)); this.loadHistory(this.history()?.pagination.page || 0); },
    });
  }
}
