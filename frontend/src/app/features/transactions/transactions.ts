import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { AbstractControl, FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { finalize, Subscription } from 'rxjs';
import { FinanceApi } from '../../core/finance/finance-api';
import { Page, StatementFilter, Transaction, TransactionInput, TransactionType } from '../../core/finance/finance-models';
import { applyFields, financeError } from '../../core/finance/finance-errors';
import { formatMoney, instantFromLocal, localDateTime, normalizeAmount } from '../../core/finance/money';
import { PageControls } from '../../shared/page-controls/page-controls';
import { ResourcePicker } from '../../shared/resource-picker/resource-picker';

@Component({
  selector: 'app-transactions',
  imports: [ReactiveFormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, DatePipe, PageControls, ResourcePicker],
  templateUrl: './transactions.html', styleUrl: '../finance/finance.scss',
})
export class Transactions {
  private readonly api = inject(FinanceApi);
  private readonly destroyRef = inject(DestroyRef);
  private readonly builder = inject(FormBuilder);
  private request?: Subscription;
  private filter: StatementFilter = {};
  private operation?: { signature: string; key: string };
  protected readonly data = signal<Page<Transaction> | null>(null);
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly error = signal('');
  protected readonly listError = signal('');
  protected readonly filterError = signal('');
  protected readonly success = signal('');
  protected readonly refreshWallets = signal(0);
  protected readonly formatMoney = formatMoney;
  protected readonly form = this.builder.nonNullable.group({
    walletId: ['', Validators.required], categoryId: ['', Validators.required], type: ['EXPENSE' as TransactionType, Validators.required],
    amount: ['', (control: AbstractControl<string>) => normalizeAmount(control.value) ? null : { amount: true }],
    occurredAt: [localDateTime(), (control: AbstractControl<string>) => instantFromLocal(control.value) ? null : { date: true }],
    description: ['', [Validators.maxLength(280), Validators.pattern(/^[^\0]*$/)]],
  });
  protected readonly filters = this.builder.nonNullable.group({
    walletId: [''], categoryId: [''], type: ['' as '' | TransactionType], from: [''], to: [''],
  });

  constructor() {
    this.form.controls.type.valueChanges.pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.form.controls.categoryId.setValue(''));
    this.filters.controls.type.valueChanges.pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.filters.controls.categoryId.setValue(''));
    this.load(0);
  }

  protected fieldError(field: 'walletId' | 'categoryId'): string {
    const control = this.form.controls[field];
    return control.touched && control.invalid ? String(control.getError('server') ?? 'Selecione uma opção.') : '';
  }

  protected select(field: 'walletId' | 'categoryId', value: string): void {
    this.form.controls[field].setValue(value); this.form.controls[field].markAsTouched();
  }

  protected load(page: number): void {
    this.request?.unsubscribe(); this.loading.set(true); this.listError.set('');
    this.request = this.api.transactions(page, this.filter).pipe(takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loading.set(false))).subscribe({
      next: value => this.data.set(value), error: (error: unknown) => this.listError.set(financeError(error).message),
    });
  }

  protected applyFilters(): void {
    this.filterError.set('');
    const values = this.filters.getRawValue();
    const from = values.from ? instantFromLocal(values.from) : undefined;
    const to = values.to ? instantFromLocal(values.to) : undefined;
    if (from === null || to === null || (from && to && to <= from)) {
      this.filterError.set('Informe datas válidas. O fim deve ser posterior ao início.'); return;
    }
    this.filter = { walletId: values.walletId || undefined, categoryId: values.categoryId || undefined,
      type: values.type || undefined, from, to };
    this.load(0);
  }

  protected clearFilters(): void {
    this.filters.reset({ walletId: '', categoryId: '', type: '', from: '', to: '' });
    this.filterError.set(''); this.filter = {}; this.load(0);
  }

  protected create(): void {
    if (this.saving()) return;
    this.error.set(''); this.success.set('');
    if (this.form.invalid) { this.form.markAllAsTouched(); this.error.set('Confira os campos do lançamento.'); return; }
    const values = this.form.getRawValue();
    const input: TransactionInput = { walletId: values.walletId, categoryId: values.categoryId, type: values.type,
      amount: normalizeAmount(values.amount)!, occurredAt: instantFromLocal(values.occurredAt)!, description: values.description.trim() };
    const signature = JSON.stringify(input);
    if (!this.operation || this.operation.signature !== signature) this.operation = { signature, key: crypto.randomUUID() };
    this.saving.set(true);
    this.api.createTransaction(input, this.operation.key).pipe(takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false))).subscribe({
      next: () => {
        this.operation = undefined;
        this.form.reset({ walletId: values.walletId, categoryId: values.categoryId, type: values.type,
          amount: '', occurredAt: localDateTime(), description: '' }, { emitEvent: false });
        this.success.set('Lançamento registrado. Os filtros atuais do extrato continuam ativos.');
        this.refreshWallets.update(value => value + 1); this.load(0);
      },
      error: (error: unknown) => {
        const failure = financeError(error); this.error.set(failure.message); applyFields(this.form, failure.fields);
      },
    });
  }
}
