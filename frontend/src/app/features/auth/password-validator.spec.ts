import { FormControl } from '@angular/forms';
import { passwordValidator } from './password-validator';

describe('Password validator', () => {
  it('enforces the same Unicode and UTF-8 bounds as the backend', () => {
    for (const value of ['short', ' '.repeat(20), 'é'.repeat(37), '😀'.repeat(11), 'a'.repeat(73)]) {
      expect(passwordValidator(new FormControl(value, { nonNullable: true }))).not.toBeNull();
    }
    for (const value of ['é'.repeat(36), '😀'.repeat(12), 'a'.repeat(72), ' local-test-password ']) {
      expect(passwordValidator(new FormControl(value, { nonNullable: true }))).toBeNull();
    }
  });

  it('rejects an unpaired surrogate rather than silently changing it during UTF-8 encoding', () => {
    expect(passwordValidator(new FormControl('a'.repeat(12) + '\uD800', { nonNullable: true }))).not.toBeNull();
  });
});
