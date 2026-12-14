import { Component, computed, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { AbstractControl, ValidationErrors } from '@angular/forms';
import { map, startWith, switchMap } from 'rxjs';

type MessageFn = (detail: unknown) => string;

const MESSAGES: Record<string, MessageFn> = {
  required: () => 'Bu alan boş olamaz',
  email: () => 'Geçerli bir e-posta adresi giriniz',
  minlength: (e) => `En az ${(e as { requiredLength: number }).requiredLength} karakter olmalıdır`,
  maxlength: (e) => `En fazla ${(e as { requiredLength: number }).requiredLength} karakter olabilir`,
  passwordPattern: () => 'Şifre en az bir harf ve bir rakam içermelidir',
  passwordBytes: () => 'Şifre çok uzun: ç, ğ, ı, İ, ö, ş, ü gibi harfler iki karakter sayılır (en fazla 72)',
  mismatch: () => 'Şifreler eşleşmiyor',
  min: (e) => `En az ${(e as { min: number }).min} olmalıdır`,
  max: (e) => `En fazla ${(e as { max: number }).max} olabilir`,
  server: (message) => String(message),
  // Özel doğrulayıcılar mesajını kendisi verir: { message: 'Tutar 0'dan büyük olmalı' }
  message: (message) => String(message),
};

/** Kontrol dokunulduktan (touched) sonraki ilk hatanın metni; hata yoksa null. */
export function firstErrorMessage(control: AbstractControl): string | null {
  if (!control.touched || !control.errors) {
    return null;
  }
  const [key, detail] = Object.entries(control.errors as ValidationErrors)[0];
  return MESSAGES[key]?.(detail) ?? 'Geçersiz değer';
}

/**
 * Alan altı hata metni:
 *   <input formControlName="email" ...> <app-field-error [control]="form.controls.email" />
 */
@Component({
  selector: 'app-field-error',
  template: `
    @if (message(); as text) {
      <div class="invalid-feedback d-block" role="alert">{{ text }}</div>
    }
  `,
})
export class FieldError {
  readonly control = input.required<AbstractControl>();

  // Kontrolün her olayında (değer, dokunulma, durum) yeniden hesaplanır
  private readonly state = toSignal(
    toObservable(this.control).pipe(
      switchMap((control) => control.events.pipe(startWith(null), map(() => firstErrorMessage(control)))),
    ),
    { initialValue: null },
  );

  protected readonly message = computed(() => this.state());
}
