import { AbstractControl, ValidationErrors, ValidatorFn, Validators } from '@angular/forms';

/** Backend PasswordRules ile aynı: 8–72 karakter, en az bir harf ve bir rakam. */
export const PASSWORD_MIN = 8;
export const PASSWORD_MAX = 72;
const PASSWORD_PATTERN = /^(?=.*\p{L})(?=.*\d).*$/u;

/** BCrypt 72 byte işler; Türkçe harfler UTF-8'de 2 byte olduğu için karakter sınırı tek başına yetmez. */
export const PASSWORD_MAX_BYTES = 72;
const utf8 = new TextEncoder();

export const passwordValidators: ValidatorFn[] = [
  Validators.required,
  Validators.minLength(PASSWORD_MIN),
  Validators.maxLength(PASSWORD_MAX),
  (control) => (!control.value || PASSWORD_PATTERN.test(control.value) ? null : { passwordPattern: true }),
  (control) =>
    typeof control.value === 'string' && utf8.encode(control.value).length > PASSWORD_MAX_BYTES
      ? { passwordBytes: true }
      : null,
];

/** Grup doğrulayıcı: `confirmField` alanı `field` ile aynı olmalı. Hata onay alanının üstüne yazılır. */
export function matchFields(field: string, confirmField: string): ValidatorFn {
  return (group: AbstractControl): ValidationErrors | null => {
    const confirm = group.get(confirmField);
    if (!confirm) {
      return null;
    }
    const mismatch = !!confirm.value && group.get(field)?.value !== confirm.value;
    const { mismatch: _old, ...others } = confirm.errors ?? {};
    const next = mismatch ? { ...others, mismatch: true } : others;
    confirm.setErrors(Object.keys(next).length ? next : null);
    return null;
  };
}

/** Yalnızca boşluktan oluşan metin boş sayılır (backend @NotBlank ile aynı). Boş değer Validators.required'ın işi. */
export const notBlank: ValidatorFn = (control) =>
  typeof control.value === 'string' && control.value.length > 0 && control.value.trim() === '' ? { required: true } : null;
