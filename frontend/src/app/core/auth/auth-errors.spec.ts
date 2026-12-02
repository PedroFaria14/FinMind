import { HttpErrorResponse } from '@angular/common/http';
import { authErrorDisplay } from './auth-errors';

describe('Authentication error boundary', () => {
  it('does not trust arbitrary backend details or inherited object keys as messages', () => {
    for (const code of ['unknown', '__proto__', 'toString']) {
      const display = authErrorDisplay(new HttpErrorResponse({ status: 500,
        error: { code, detail: 'database-password-must-not-be-shown' } }));
      expect(typeof display.message).toBe('string');
      expect(display.message).not.toContain('database-password');
    }
  });

  it('only accepts bounded messages for known form fields', () => {
    const display = authErrorDisplay(new HttpErrorResponse({ status: 400, error: {
      code: 'VALIDATION_ERROR', details: [
        { field: 'email', message: 'Informe um e-mail válido.' },
        { field: 'passwordHash', message: 'must-not-appear' },
        { field: 'password', message: 'x'.repeat(257) },
      ],
    } }));
    expect(display.fields).toEqual({ email: 'Informe um e-mail válido.' });
  });
});
