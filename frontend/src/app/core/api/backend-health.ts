import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable, timeout } from 'rxjs';

export type HealthStatus = 'UP' | 'DOWN' | 'OUT_OF_SERVICE' | 'UNKNOWN';

@Injectable({ providedIn: 'root' })
export class BackendHealth {
  private readonly http = inject(HttpClient);

  check(): Observable<HealthStatus> {
    return this.http.get<unknown>('/actuator/health/readiness').pipe(
      timeout(5_000),
      map((response) => {
        if (
          typeof response !== 'object' ||
          response === null ||
          !('status' in response) ||
          typeof response.status !== 'string' ||
          !['UP', 'DOWN', 'OUT_OF_SERVICE', 'UNKNOWN'].includes(response.status)
        ) {
          throw new Error('Invalid health response');
        }
        return response.status as HealthStatus;
      }),
    );
  }
}
