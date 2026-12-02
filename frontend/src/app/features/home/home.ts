import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { BackendHealth } from '../../core/api/backend-health';

type ConnectionState = 'idle' | 'checking' | 'available' | 'unavailable';

@Component({
  selector: 'app-home',
  imports: [MatButtonModule, MatProgressSpinnerModule],
  templateUrl: './home.html',
  styleUrl: './home.scss',
})
export class Home {
  private readonly backend = inject(BackendHealth);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly connection = signal<ConnectionState>('idle');

  protected checkConnection(): void {
    if (this.connection() === 'checking') return;

    this.connection.set('checking');
    this.backend.check().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (status) => this.connection.set(status === 'UP' ? 'available' : 'unavailable'),
      error: () => this.connection.set('unavailable'),
    });
  }
}
