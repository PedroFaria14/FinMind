import { Component, DestroyRef, computed, inject, input, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { finalize, Observable, Subscription } from 'rxjs';
import { FinanceApi } from '../../core/finance/finance-api';
import { Category, Page, TransactionType, Wallet } from '../../core/finance/finance-models';
import { applyFields, financeError } from '../../core/finance/finance-errors';
import { formatMoney } from '../../core/finance/money';
import { PageControls } from '../../shared/page-controls/page-controls';

@Component({
  selector: 'app-finance-catalog', imports: [ReactiveFormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, PageControls],
  templateUrl: './catalog.html', styleUrl: './finance.scss',
})
export class FinanceCatalog implements OnInit {
  readonly kind = input.required<'wallet' | 'category'>();
  protected readonly isWallet = computed(() => this.kind() === 'wallet');
  protected readonly title = computed(() => this.isWallet() ? 'Carteiras' : 'Categorias');
  private readonly api = inject(FinanceApi);
  private readonly destroyRef = inject(DestroyRef);
  private request?: Subscription;
  protected readonly data = signal<Page<Wallet | Category> | null>(null);
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly error = signal('');
  protected readonly listError = signal('');
  protected readonly success = signal('');
  protected readonly form = inject(FormBuilder).nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(80), Validators.pattern(/^[^\0]*$/)]],
    type: ['EXPENSE' as TransactionType, Validators.required],
  });

  ngOnInit(): void { this.load(0); }
  protected balance(item: Wallet | Category): string | null { return 'balance' in item ? formatMoney(item.balance) : null; }
  protected typeLabel(item: Wallet | Category): string { return 'type' in item && item.type === 'INCOME' ? 'Receita' : 'Despesa'; }

  protected load(page: number): void {
    this.request?.unsubscribe(); this.loading.set(true); this.listError.set('');
    const request: Observable<Page<Wallet | Category>> = this.isWallet() ? this.api.wallets(page) : this.api.categories(page);
    this.request = request.pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.loading.set(false))).subscribe({
      next: value => this.data.set(value), error: (error: unknown) => this.listError.set(financeError(error).message),
    });
  }

  protected create(): void {
    if (this.saving()) return;
    this.form.controls.name.setValue(this.form.controls.name.value.trim());
    this.error.set(''); this.success.set('');
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.saving.set(true);
    const { name, type } = this.form.getRawValue();
    const request: Observable<Wallet | Category> = this.isWallet() ? this.api.createWallet(name) : this.api.createCategory(name, type);
    request.pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.saving.set(false))).subscribe({
      next: () => {
        this.form.controls.name.reset('');
        this.success.set(this.isWallet() ? 'Carteira criada com saldo zero.' : 'Categoria criada.'); this.load(0);
      },
      error: (error: unknown) => {
        const failure = financeError(error); this.error.set(failure.message); applyFields(this.form, failure.fields);
      },
    });
  }
}
