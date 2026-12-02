import { AbstractControl, ValidationErrors } from '@angular/forms';

export function passwordValidator(control: AbstractControl<string>): ValidationErrors | null {
  const value = control.value;
  if (value.length > 72) return { passwordPolicy: true };
  const points = Array.from(value);
  const hasUnpairedSurrogate = points.some((point) => point.length === 1 && /[\uD800-\uDFFF]/.test(point));
  return value.trim().length > 0 && points.length >= 12 && !hasUnpairedSurrogate && new TextEncoder().encode(value).length <= 72
    ? null : { passwordPolicy: true };
}
