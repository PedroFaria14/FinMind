import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { BackendHealth } from './backend-health';

describe('BackendHealth', () => {
  afterEach(() => vi.useRealTimers());

  it('cancels a request after five seconds instead of leaving the UI loading forever', async () => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const onError = vi.fn();
    TestBed.inject(BackendHealth).check().subscribe({ error: onError });
    const request = http.expectOne('/actuator/health/readiness');

    await vi.advanceTimersByTimeAsync(5_000);

    expect(onError).toHaveBeenCalledOnce();
    expect(request.cancelled).toBe(true);
    http.verify();
  });
});
