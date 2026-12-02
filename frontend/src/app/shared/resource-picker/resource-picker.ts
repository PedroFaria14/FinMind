import { Component, DestroyRef, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize, map, Subscription } from 'rxjs';
import { FinanceApi } from '../../core/finance/finance-api';
import { Pagination, TransactionType } from '../../core/finance/finance-models';
import { financeError } from '../../core/finance/finance-errors';
import { formatMoney } from '../../core/finance/money';
import { PageControls } from '../page-controls/page-controls';

let pickerId = 0;
@Component({
  selector: 'app-resource-picker', imports: [PageControls],
  template: `
    <div class="picker">
      <label [for]="id">{{ label() }}</label>
      <select [id]="id" [value]="value()" [disabled]="disabled() || loading()"
        [attr.aria-invalid]="!!error()" [attr.aria-describedby]="error() ? id + '-error' : null"
        (change)="select($event)">
        <option value="" [selected]="!value()">{{ optional() ? 'Todas' : 'Selecione' }}</option>
        @if (value() && !visibleSelection()) { <option [value]="value()" [selected]="true">{{ selectionLabel || value() }}</option> }
        @for (option of options(); track option.id) { <option [value]="option.id" [selected]="value() === option.id">{{ option.label }}</option> }
      </select>
      @if (loading()) { <p role="status">Carregando opções…</p> }
      @if (error()) { <p [id]="id + '-error'" class="error">{{ error() }}</p> }
      @if (failure()) {
        <p role="alert">{{ failure() }}</p><button type="button" (click)="load(pageIndex)">Recarregar opções</button>
      }
      @if (meta(); as pagination) {
        @if (!loading() && !pagination.totalItems) { <p>Nenhuma opção. Crie {{ kind() === 'wallet' ? 'uma carteira' : 'uma categoria deste tipo' }} no menu.</p> }
        @if (pagination.totalPages > 1 || pagination.page > 0) {
          <app-page-controls [meta]="pagination" [label]="label()" [disabled]="disabled() || loading()" (pageChange)="load($event)" />
        }
      }
    </div>`,
  styles: `.picker { min-width:0; } label { display:block; font-weight:600; margin-bottom:.5rem; }
    select { width:100%; min-width:0; min-height:44px; padding:.65rem; font:inherit; border:1px solid #63766a; border-radius:.25rem; background:white; }
    p { font-size:.875rem; line-height:1.5; margin:.5rem 0; } .error,[role=alert] { color:#9e2020; }
    button { min-height:44px; }`,
})
export class ResourcePicker {
  readonly kind = input.required<'wallet' | 'category'>();
  readonly label = input.required<string>();
  readonly type = input<TransactionType | undefined>();
  readonly value = input('');
  readonly optional = input(false);
  readonly disabled = input(false);
  readonly error = input('');
  readonly refresh = input(0);
  readonly valueChange = output<string>();
  protected readonly id = `finance-picker-${++pickerId}`;
  protected readonly options = signal<{ id: string; label: string }[]>([]);
  protected readonly meta = signal<Pagination | null>(null);
  protected readonly loading = signal(false);
  protected readonly failure = signal('');
  protected pageIndex = 0;
  protected selectionLabel = '';
  private previousType: TransactionType | undefined;
  private readonly api = inject(FinanceApi);
  private readonly destroyRef = inject(DestroyRef);
  private request?: Subscription;

  constructor() {
    effect(() => {
      const type = this.type(); this.kind(); this.refresh();
      untracked(() => {
        if (type !== this.previousType) { this.pageIndex = 0; this.previousType = type; }
        this.load(this.pageIndex);
      });
    });
  }

  protected visibleSelection(): boolean { return this.options().some(item => item.id === this.value()); }
  protected select(event: Event): void {
    const id = (event.target as HTMLSelectElement).value;
    this.selectionLabel = this.options().find(item => item.id === id)?.label ?? '';
    this.valueChange.emit(id);
  }
  protected load(page: number): void {
    this.request?.unsubscribe(); this.loading.set(true); this.failure.set(''); this.pageIndex = page;
    const request = this.kind() === 'wallet'
      ? this.api.wallets(page).pipe(map(value => ({ pagination: value.pagination,
          options: value.items.map(item => ({ id: item.id, label: `${item.name} — ${formatMoney(item.balance)}` })) })))
      : this.api.categories(page, this.type()).pipe(map(value => ({ pagination: value.pagination,
          options: value.items.map(item => ({ id: item.id, label: `${item.name} (${item.type === 'INCOME' ? 'Receita' : 'Despesa'})` })) })));
    this.request = request.pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.loading.set(false))).subscribe({
      next: value => { this.options.set(value.options); this.meta.set(value.pagination); },
      error: (error: unknown) => this.failure.set(financeError(error).message),
    });
  }
}
