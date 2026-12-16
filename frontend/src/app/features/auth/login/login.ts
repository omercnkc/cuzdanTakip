import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { safeReturnUrl } from '../../../core/auth/return-url';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { AuthCard } from '../auth-card';

/** Kayıt ekranından gelinirse e-posta ön doldurulur ve bilgi mesajı gösterilir (router state; URL'de görünmez). */
export interface LoginNavigationState {
  email?: string;
  registered?: boolean;
}

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule, RouterLink, AuthCard, FieldError],
  template: `
    <app-auth-card title="Giriş yap" subtitle="Hesabına giriş yaparak devam et">
      @if (registered) {
        <div class="alert alert-success small py-2" role="status">Kaydın tamamlandı, şimdi giriş yapabilirsin.</div>
      }
      @if (formError(); as message) {
        <div class="alert alert-danger small py-2" role="alert">{{ message }}</div>
      }

      <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
        <div class="mb-3">
          <label for="email" class="form-label">E-posta</label>
          <input id="email" type="email" class="form-control" formControlName="email" autocomplete="username"
                 [class.is-invalid]="invalid('email')" />
          <app-field-error [control]="form.controls.email" />
        </div>
        <div class="mb-4">
          <label for="password" class="form-label">Şifre</label>
          <div class="input-group has-validation">
            <input id="password" class="form-control" formControlName="password" autocomplete="current-password"
                   [type]="showPassword() ? 'text' : 'password'" [class.is-invalid]="invalid('password')" />
            <button type="button" class="btn btn-outline-secondary" (click)="showPassword.set(!showPassword())"
                    [attr.aria-label]="showPassword() ? 'Şifreyi gizle' : 'Şifreyi göster'">
              <i class="bi" [class.bi-eye]="!showPassword()" [class.bi-eye-slash]="showPassword()" aria-hidden="true"></i>
            </button>
          </div>
          <app-field-error [control]="form.controls.password" />
        </div>
        <button type="submit" class="btn btn-primary w-100" [disabled]="submitting()"
                [class.shake]="shake()" (animationend)="shake.set(false)">
          @if (submitting()) {
            <span class="spinner-border spinner-border-sm me-1" aria-hidden="true"></span>
          }
          Giriş yap
        </button>
      </form>

      <span footer>Hesabın yok mu? <a routerLink="/register">Kayıt ol</a></span>
    </app-auth-card>
  `,
  styles: `
    // Hatalı girişte düğme "hayır" der gibi sağa sola sallanır (macOS şifre ekranındaki gibi).
    // translateX adımları giderek küçülür: sönümlenen bir titreşim. Hata mesajı ve kırmızı alan yine görünür;
    // animasyon yalnızca ek bir ipucu, tek başına anlam taşımaz.
    .shake { animation: shake .6s cubic-bezier(.36, .07, .19, .97); }
    @keyframes shake {
      10%, 90% { transform: translateX(-3px); }
      20%, 80% { transform: translateX(6px); }
      30%, 50%, 70% { transform: translateX(-11px); }
      40%, 60% { transform: translateX(11px); }
    }
    @media (prefers-reduced-motion: reduce) { .shake { animation: none; } }
  `,
})
export class Login {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  private readonly navState = (this.router.currentNavigation()?.extras.state ?? {}) as LoginNavigationState;
  protected readonly registered = !!this.navState.registered;

  protected readonly form = inject(NonNullableFormBuilder).group({
    email: [this.navState.email ?? '', [Validators.required, Validators.email]],
    password: ['', Validators.required],
  });

  protected readonly submitting = signal(false);
  protected readonly formError = signal<string | null>(null);
  protected readonly showPassword = signal(false);
  /** Sunucu girişi reddedince true: düğme bir kez sallanır, animasyon bitince şablon false yapar. */
  protected readonly shake = signal(false);

  protected invalid(name: 'email' | 'password'): boolean {
    const control = this.form.controls[name];
    return control.touched && control.invalid;
  }

  protected submit(): void {
    this.formError.set(null);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.submitting.set(true);
    const { email, password } = this.form.getRawValue();

    this.auth
      .login({ email: email.trim(), password })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          const returnUrl = safeReturnUrl(this.route.snapshot.queryParamMap.get('returnUrl'));
          void this.router.navigateByUrl(returnUrl, { replaceUrl: true });
        },
        // Yanlış şifre (401), kilitli hesap (423), engelli hesap (403): hepsi form üstünde
        error: (error: unknown) => {
          this.form.controls.password.reset();
          this.formError.set(applyServerErrors(this.form, error));
          this.shake.set(true);
        },
      });
  }
}
