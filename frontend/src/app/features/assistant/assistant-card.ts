import { Component, input, output } from '@angular/core';
import { DatePipe } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { AssistantCommand } from '../../core/assistant/assistant-models';
import { formatMoney, formatTotal } from '../../core/finance/money';
import { SpeechPlayer } from './speech-player';

@Component({
  selector: 'app-assistant-card', imports: [DatePipe, MatButtonModule, RouterLink, SpeechPlayer],
  template: `
    <article class="card" [attr.data-command-id]="command().commandId">
      <p class="badge">{{ command().mode === 'MOCK' ? 'Modo simulado' : 'Modo OpenAI' }} · {{ statusLabel() }}</p>
      <p class="muted">Processado em {{ command().createdAt | date:'dd/MM/yyyy HH:mm:ss':'UTC' }} UTC.</p>
      <p>{{ command().message }}</p>
      @if (command().proposal; as proposal) {
        <h3>{{ proposal.type === 'INCOME' ? 'Proposta de receita' : 'Proposta de despesa' }}</h3>
        <dl><dt>Carteira</dt><dd>{{ proposal.walletName }}</dd><dt>Categoria</dt><dd>{{ proposal.categoryName }}</dd>
          <dt>Valor</dt><dd class="amount">{{ money(proposal.amount) }}</dd>
          <dt>Data de referência</dt><dd>{{ reference(proposal.referenceDate) }} · {{ command().timeZone }}</dd></dl>
        <p class="muted">Validade até {{ command().expiresAt | date:'dd/MM/yyyy HH:mm:ss':'UTC' }} UTC. A validade é verificada pelo servidor.</p>
        @if (command().status === 'PENDING') {
          <button mat-flat-button type="button" [disabled]="busy()" (click)="confirm.emit(command().commandId)">{{ busy() ? 'Confirmando…' : 'Confirmar lançamento' }}</button>
        }
      }
      @if (command().transactionId; as id) { <p class="confirmed" role="status">Lançamento persistido: {{ id }}</p><a mat-button routerLink="/transactions">Conferir extrato</a> }
      @if (command().data?.balance; as wallet) { <h3>Saldo consultado · {{ wallet.name }}</h3><p class="amount">{{ money(wallet.balance) }}</p> }
      @if (command().data?.summary; as summary) {
        <h3>Total de despesas</h3><p class="amount">{{ total(summary.total) }}</p><p>{{ summary.count }} lançamentos no período.</p>
        <p class="muted">De {{ summary.from | date:'dd/MM/yyyy HH:mm':'UTC' }} UTC até {{ summary.to | date:'dd/MM/yyyy HH:mm':'UTC' }} UTC, fim exclusivo.</p>
      }
      @if (command().data?.transactions; as page) {
        <h3>Lançamentos consultados</h3><p class="muted">Mostrando {{ page.items.length }} de {{ page.pagination.totalItems }}. Consulte o extrato para navegar nas demais páginas.</p>
        <ul>@for (entry of page.items; track entry.id) { <li>{{ entry.type === 'INCOME' ? 'Receita' : 'Despesa' }} · {{ entry.categoryName }} · {{ money(entry.amount) }}</li> }</ul>
      }
      <app-speech-player [command]="command()" [disabled]="busy()" />
    </article>`,
  styles: `.card { margin:1rem 0; padding:1.25rem; border:1px solid #c5d5cc; border-radius:.75rem; background:white; }
    p,dd,li { line-height:1.65; } h3 { font-size:1.1rem; } .badge,.muted { color:#46594e; font-size:.875rem; }
    dl { margin:1rem 0; } dt { font-weight:700; } dd { margin:0 0 .65rem; } .amount { font-weight:700; font-variant-numeric:tabular-nums; }
    .confirmed { color:#176545; } button,a { min-height:44px; } ul { padding-left:1.25rem; }`,
})
export class AssistantCard {
  readonly command = input.required<AssistantCommand>(); readonly busy = input(false); readonly confirm = output<string>();
  protected readonly money = formatMoney; protected readonly total = formatTotal;
  protected reference(date: string): string { return date.split('-').reverse().join('/'); }
  protected statusLabel(): string {
    return { ANSWERED: 'Consulta', NEEDS_CLARIFICATION: 'Esclarecimento necessário', PENDING: 'Aguardando sua confirmação', CONFIRMED: 'Confirmado', EXPIRED: 'Expirado' }[this.command().status];
  }
}
