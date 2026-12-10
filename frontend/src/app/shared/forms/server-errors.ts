import { AbstractControl, FormGroup } from '@angular/forms';
import { apiErrorOf, describeHttpError } from '../../core/http/http-error';

/**
 * Sunucu hatasını forma uygular: validationErrors'taki her alan ilgili kontrole `{ server: mesaj }`
 * olarak yazılır (alan altında görünür). Bir alana bağlanamayan hata için form üstünde gösterilecek
 * metin döner; tüm hatalar alanlara dağıtıldıysa null.
 *
 * `fieldErrors` ile belirli hata kodları bir alana yönlendirilebilir (ör. USER_EMAIL_EXISTS → email).
 */
export function applyServerErrors(
  form: FormGroup,
  error: unknown,
  fieldErrors: Record<string, string> = {},
): string | null {
  const body = apiErrorOf(error);

  const codeField = body ? fieldErrors[body.code] : undefined;
  if (body && codeField && form.get(codeField)) {
    setServerError(form.get(codeField)!, body.message);
    return null;
  }

  const violations = body?.validationErrors ?? [];
  const unmatched = violations.filter((v) => {
    const control = form.get(v.field);
    if (control) {
      setServerError(control, v.message);
    }
    return !control;
  });

  if (violations.length > 0 && unmatched.length === 0) {
    return null;
  }
  return unmatched.length > 0 ? unmatched.map((v) => v.message).join(' ') : describeHttpError(error).message;
}

function setServerError(control: AbstractControl, message: string): void {
  control.setErrors({ ...(control.errors ?? {}), server: message });
  control.markAsTouched();
}
