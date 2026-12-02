import { HttpClient } from '@angular/common/http';
import { computed, DestroyRef, inject, Injectable, signal } from '@angular/core';
import { Router } from '@angular/router';
import { map, Observable, tap, timeout } from 'rxjs';
import { Credentials, LoginResponse, parseLogin, parseProfile, UserProfile } from './auth-models';

interface Session { token: string; user: UserProfile; expiresAt: number; }

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly session = signal<Session | null>(null);
  private timer: ReturnType<typeof setTimeout> | undefined;
  readonly user = computed(() => this.session()?.user ?? null);

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
  }

  register(credentials: Credentials): Observable<UserProfile> {
    return this.http.post<unknown>('/api/auth/register', credentials).pipe(timeout(10_000), map(parseProfile));
  }

  login(credentials: Credentials): Observable<UserProfile> {
    return this.http.post<unknown>('/api/auth/login', credentials).pipe(
      timeout(10_000), map(parseLogin), tap((response) => this.startSession(response)),
      map((response) => response.user),
    );
  }

  currentUser(): Observable<UserProfile> {
    return this.http.get<unknown>('/api/users/me').pipe(timeout(10_000), map(parseProfile));
  }

  accessToken(): string | null {
    const current = this.session();
    if (current && current.expiresAt <= Date.now()) {
      this.expireIfCurrent(current.token);
      return null;
    }
    return current?.token ?? null;
  }

  expireIfCurrent(token: string): void {
    // An old in-flight request must not invalidate a newer login.
    if (this.session()?.token !== token) return;
    this.clear();
    void this.router.navigate(['/login'], { queryParams: { expired: '1' } });
  }

  logout(): void {
    this.clear();
    void this.router.navigate(['/login']);
  }

  private startSession(response: LoginResponse): void {
    clearTimeout(this.timer);
    const duration = response.expiresIn * 1000;
    this.session.set({ token: response.accessToken, user: response.user, expiresAt: Date.now() + duration });
    this.timer = setTimeout(() => this.expireIfCurrent(response.accessToken), duration);
  }

  private clear(): void {
    clearTimeout(this.timer);
    this.timer = undefined;
    this.session.set(null);
  }
}
