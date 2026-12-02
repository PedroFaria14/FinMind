import { Component, DestroyRef, ElementRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { toSignal } from '@angular/core/rxjs-interop';
import { computed } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ErrorStateMatcher } from '@angular/material/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../core/auth/auth-service';
import { authErrorDisplay } from '../../core/auth/auth-errors';
import { passwordValidator } from './password-validator';

@Component({
  selector: 'app-auth-page',
  imports: [ReactiveFormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, RouterLink],
  templateUrl: './auth-page.html',
  styleUrl: './auth-page.scss',
})
export class AuthPage {
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly element = inject<ElementRef<HTMLElement>>(ElementRef);
  protected readonly isRegister = this.route.snapshot.data['mode'] === 'register';
  private readonly query = toSignal(this.route.queryParamMap, { initialValue: this.route.snapshot.queryParamMap });
  protected readonly registered = computed(() => this.query().get('registered') === '1');
  protected readonly expired = computed(() => this.query().get('expired') === '1');
  protected readonly pending = signal(false);
  protected readonly error = signal('');
  protected readonly showPassword = signal(false);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    email: ['', [Validators.required, Validators.email, Validators.maxLength(254)]],
    password: ['', [passwordValidator]],
    confirmation: ['', this.isRegister ? [Validators.required] : []],
  }, {
    validators: this.isRegister ? (group) => group.get('password')?.value === group.get('confirmation')?.value
      ? null : { passwordMismatch: true } : null,
  });
  protected readonly confirmationMatcher: ErrorStateMatcher = {
    isErrorState: () => this.form.controls.confirmation.touched &&
      (this.form.controls.confirmation.invalid || this.form.hasError('passwordMismatch')),
  };

  protected normalizeEmail(): void {
    this.form.controls.email.setValue(this.form.controls.email.value.trim().toLowerCase());
  }

  protected submit(): void {
    if (this.pending()) return;
    this.normalizeEmail();
    this.error.set('');
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      queueMicrotask(() => {
        const invalid = this.element.nativeElement.querySelector<HTMLInputElement>('input.ng-invalid') ??
          this.element.nativeElement.querySelector<HTMLInputElement>('input[formcontrolname="confirmation"]');
        invalid?.focus();
      });
      return;
    }
    this.pending.set(true);
    const { email, password } = this.form.getRawValue();
    const request = this.isRegister ? this.auth.register({ email, password }) : this.auth.login({ email, password });
    request.pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.pending.set(false))).subscribe({
      next: () => {
        this.form.reset();
        void this.router.navigate([this.isRegister ? '/login' : '/account'],
          this.isRegister ? { queryParams: { registered: '1' } } : {});
      },
      error: (failure: unknown) => {
        const display = authErrorDisplay(failure);
        this.error.set(display.message);
        for (const field of ['email', 'password'] as const) {
          if (display.fields[field]) {
            this.form.controls[field].setErrors({ server: display.fields[field] });
            this.form.controls[field].markAsTouched();
          }
        }
      },
    });
  }
}
