import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { matchFields, passwordValidators } from '../../../shared/forms/validators';
import { AuthCard } from '../auth-card';
import { LoginNavigationState } from '../login/login';

type Field = 'firstName' | 'lastName' | 'email' | 'password' | 'passwordConfirm';

@Component({
  selector: 'app-register',
  imports: [ReactiveFormsModule, RouterLink, AuthCard, FieldError],
  template: `
    <app-auth-card title="Kayıt ol" subtitle="Gelir ve giderlerini takip etmeye başla">
      @if (formError(); as message) {
        <div class="alert alert-danger small py-2" role="alert">{{ message }}</div>
      }

      <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
        <div class="row g-3 mb-3">
          <div class="col-sm-6">
            <label for="firstName" class="form-label">Ad</label>
            <input id="firstName" class="form-control" formControlName="firstName" autocomplete="given-name"
                   [class.is-invalid]="invalid('firstName')" />
            <app-field-error [control]="form.controls.firstName" />
          </div>
          <div class="col-sm-6">
            <label for="lastName" class="form-label">Soyad</label>
            <input id="lastName" class="form-control" formControlName="lastName" autocomplete="family-name"
                   [class.is-invalid]="invalid('lastName')" />
            <app-field-error [control]="form.controls.lastName" />
          </div>
        </div>
        <div class="mb-3">
          <label for="email" class="form-label">E-posta</label>
          <input id="email" type="email" class="form-control" formControlName="email" autocomplete="email"
                 [class.is-invalid]="invalid('email')" />
          <app-field-error [control]="form.controls.email" />
        </div>
        <div class="mb-3">
          <label for="password" class="form-label">Şifre</label>
          <input id="password" type="password" class="form-control" formControlName="password" autocomplete="new-password"
                 aria-describedby="passwordHelp" [class.is-invalid]="invalid('password')" />
          <app-field-error [control]="form.controls.password" />
          <div id="passwordHelp" class="form-text">En az 8 karakter; en az bir harf ve bir rakam.</div>
        </div>
        <div class="mb-4">
          <label for="passwordConfirm" class="form-label">Şifre (tekrar)</label>
          <input id="passwordConfirm" type="password" class="form-control" formControlName="passwordConfirm"
                 autocomplete="new-password" [class.is-invalid]="invalid('passwordConfirm')" />
          <app-field-error [control]="form.controls.passwordConfirm" />
        </div>
        <button type="submit" class="btn btn-primary w-100" [disabled]="submitting()">
          @if (submitting()) {
            <span class="spinner-border spinner-border-sm me-1" aria-hidden="true"></span>
          }
          Kayıt ol
        </button>
      </form>

      <span footer>Zaten hesabın var mı? <a routerLink="/login">Giriş yap</a></span>
    </app-auth-card>
  `,
})
export class Register {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly form = inject(NonNullableFormBuilder).group(
    {
      firstName: ['', [Validators.required, Validators.maxLength(50)]],
      lastName: ['', [Validators.required, Validators.maxLength(50)]],
      email: ['', [Validators.required, Validators.email, Validators.maxLength(255)]],
      password: ['', passwordValidators],
      passwordConfirm: ['', Validators.required],
    },
    { validators: matchFields('password', 'passwordConfirm') },
  );

  protected readonly submitting = signal(false);
  protected readonly formError = signal<string | null>(null);

  protected invalid(name: Field): boolean {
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
    const { firstName, lastName, email, password } = this.form.getRawValue();
    const request = { firstName: firstName.trim(), lastName: lastName.trim(), email: email.trim(), password };

    this.auth
      .register(request)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: (user) => {
          const state: LoginNavigationState = { email: user.email, registered: true };
          void this.router.navigate(['/login'], { state });
        },
        error: (error: unknown) =>
          this.formError.set(applyServerErrors(this.form, error, { USER_EMAIL_EXISTS: 'email' })),
      });
  }
}
