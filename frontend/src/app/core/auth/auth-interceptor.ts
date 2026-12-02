import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { AuthService } from './auth-service';

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  // Deliberately do not send credentials to absolute URLs, health checks or other origins.
  if (!request.url.startsWith('/api/')) return next(request);
  const auth = inject(AuthService);
  const token = request.url.startsWith('/api/auth/') ? null : auth.accessToken();
  const headers: Record<string, string> = { 'Accept-Language': 'pt-BR' };
  if (token) headers['Authorization'] = `Bearer ${token}`;
  return next(request.clone({ setHeaders: headers })).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === 401 && token) auth.expireIfCurrent(token);
      return throwError(() => error);
    }),
  );
};
