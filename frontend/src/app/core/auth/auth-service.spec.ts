import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, provideRouter, Router, RouterStateSnapshot, UrlTree } from '@angular/router';
import { AuthService } from './auth-service';
import { authInterceptor } from './auth-interceptor';
import { authGuard } from './auth-guard';
import { parseLogin, parseProfile } from './auth-models';

const profile = {
  id: '0e451b8a-4108-40fd-84b1-663910c0c490', email: 'person@example.com',
  role: 'USER', createdAt: '2026-12-01T12:00:00Z',
};
const loginResponse = { accessToken: 'header.payload.signature', tokenType: 'Bearer', expiresIn: 900, user: profile };
const credentials = { email: 'person@example.com', password: 'local-test-password' };

describe('Authentication client and interceptor', () => {
  let auth: AuthService;
  let http: HttpTestingController;
  let client: HttpClient;
  let router: Router;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [
      provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting(), provideRouter([]),
    ] });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
    client = TestBed.inject(HttpClient);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  function login(token = loginResponse.accessToken) {
    auth.login(credentials).subscribe();
    const request = http.expectOne('/api/auth/login');
    expect(request.request.headers.has('Authorization')).toBe(false);
    expect(request.request.headers.get('Accept-Language')).toBe('pt-BR');
    request.flush({ ...loginResponse, accessToken: token });
  }

  it('starts unauthenticated and registration never opens a session', () => {
    expect(auth.accessToken()).toBeNull();
    auth.register(credentials).subscribe();
    http.expectOne('/api/auth/register').flush(profile);
    expect(auth.user()).toBeNull();
    expect(auth.accessToken()).toBeNull();
  });

  it('keeps the token only in memory and logout clears the session', () => {
    const storage = vi.spyOn(Storage.prototype, 'setItem');
    login();
    expect(auth.user()?.email).toBe(profile.email);
    expect(auth.accessToken()).toBe(loginResponse.accessToken);
    auth.logout();
    expect(auth.accessToken()).toBeNull();
    expect(auth.user()).toBeNull();
    expect(storage).not.toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith(['/login']);
  });

  it('attaches a bearer only to the relative application API', () => {
    login();
    client.get('/api/users/me').subscribe();
    const own = http.expectOne('/api/users/me');
    expect(own.request.headers.get('Authorization')).toBe(`Bearer ${loginResponse.accessToken}`);
    own.flush(profile);
    for (const url of ['https://external.example/api/users/me', '//external.example/api/users/me', '/actuator/health/readiness']) {
      client.get(url).subscribe();
      const request = http.expectOne(url);
      expect(request.request.headers.has('Authorization')).toBe(false);
      request.flush({});
    }
  });

  it('expires locally after fifteen minutes', async () => {
    vi.useFakeTimers();
    login();
    await vi.advanceTimersByTimeAsync(900_000);
    expect(auth.accessToken()).toBeNull();
    expect(auth.user()).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/login'], { queryParams: { expired: '1' } });
  });

  it('checks wall-clock expiry even when background timers have not run', () => {
    vi.useFakeTimers();
    login();
    vi.setSystemTime(Date.now() + 900_001);
    expect(auth.accessToken()).toBeNull();
  });

  it('clears the current session on a protected request returning 401', () => {
    login();
    auth.currentUser().subscribe({ error: () => undefined });
    http.expectOne('/api/users/me').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(auth.user()).toBeNull();
  });

  it('does not clear a newer session after a stale request returns 401', () => {
    login();
    auth.currentUser().subscribe({ error: () => undefined });
    const oldRequest = http.expectOne('/api/users/me');
    login('new.payload.signature');
    oldRequest.flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(auth.accessToken()).toBe('new.payload.signature');
    expect(router.navigate).not.toHaveBeenCalled();
  });

  it('does not log out on forbidden or temporarily unavailable responses', () => {
    login();
    for (const status of [403, 503]) {
      auth.currentUser().subscribe({ error: () => undefined });
      http.expectOne('/api/users/me').flush({}, { status, statusText: 'Failure' });
      expect(auth.user()).not.toBeNull();
    }
  });

  it('does not accept an invalid successful login payload', () => {
    const onError = vi.fn();
    auth.login(credentials).subscribe({ error: onError });
    http.expectOne('/api/auth/login').flush({ ...loginResponse, expiresIn: '900' });
    expect(onError).toHaveBeenCalledOnce();
    expect(auth.user()).toBeNull();
  });

  it('guard redirects guests and allows only a live local session', () => {
    const runGuard = () => TestBed.runInInjectionContext(() => authGuard(
      {} as ActivatedRouteSnapshot, {} as RouterStateSnapshot,
    ));
    const guest = runGuard();
    expect(guest).toBeInstanceOf(UrlTree);
    expect(router.serializeUrl(guest as UrlTree)).toBe('/login');
    login();
    expect(runGuard()).toBe(true);
  });

  it('validates profiles and whitelists public fields', () => {
    expect(parseProfile({ ...profile, passwordHash: 'must-not-be-retained' })).not.toHaveProperty('passwordHash');
    expect(() => parseProfile({ ...profile, role: 'ADMIN' })).toThrow();
    expect(() => parseProfile({ ...profile, id: 'invalid' })).toThrow();
    expect(() => parseLogin({ ...loginResponse, tokenType: 'Other' })).toThrow();
  });
});
