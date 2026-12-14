import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormControl, NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { apiErrorOf, describeHttpError } from '../../core/http/http-error';
import { ConfirmService } from '../../core/services/confirm.service';
import { ToastService } from '../../core/services/toast.service';
import { FieldError } from '../../shared/forms/field-error';
import { applyServerErrors } from '../../shared/forms/server-errors';
import { matchFields, passwordValidators } from '../../shared/forms/validators';
import { NotificationPreferencesCard } from '../notifications/notification-preferences/notification-preferences';
import { ProfileService } from './profile.service';

@Component({
  selector: 'app-profile',
  imports: [ReactiveFormsModule, DatePipe, FieldError, RouterLink, NotificationPreferencesCard],
  template: `
    <div class="row g-4">
      <div class="col-lg-6">
        <div class="card h-100">
          <div class="card-body">
            <h2 class="h6 mb-3">Profil bilgileri</h2>
            @if (profileError(); as message) {
              <div class="alert alert-danger small py-2" role="alert">{{ message }}</div>
            }
            <form [formGroup]="profileForm" (ngSubmit)="saveProfile()" novalidate>
              <div class="row g-3 mb-3">
                <div class="col-sm-6">
                  <label for="firstName" class="form-label">Ad</label>
                  <input id="firstName" class="form-control" formControlName="firstName" autocomplete="given-name"
                         [class.is-invalid]="profileForm.controls.firstName.touched && profileForm.controls.firstName.invalid" />
                  <app-field-error [control]="profileForm.controls.firstName" />
                </div>
                <div class="col-sm-6">
                  <label for="lastName" class="form-label">Soyad</label>
                  <input id="lastName" class="form-control" formControlName="lastName" autocomplete="family-name"
                         [class.is-invalid]="profileForm.controls.lastName.touched && profileForm.controls.lastName.invalid" />
                  <app-field-error [control]="profileForm.controls.lastName" />
                </div>
              </div>
              <dl class="row small mb-3">
                <dt class="col-5 text-body-secondary fw-normal">E-posta</dt>
                <dd class="col-7">{{ user()?.email }}</dd>
                <dt class="col-5 text-body-secondary fw-normal">Rol</dt>
                <dd class="col-7">{{ roleLabel() }}</dd>
                <dt class="col-5 text-body-secondary fw-normal">Üyelik tarihi</dt>
                <dd class="col-7">{{ user()?.createdAt | date: 'd MMMM y' }}</dd>
                <dt class="col-5 text-body-secondary fw-normal">Son giriş</dt>
                <dd class="col-7 mb-0">{{ user()?.lastLoginAt ? (user()!.lastLoginAt | date: 'd MMMM y HH:mm') : '—' }}</dd>
              </dl>
              <button type="submit" class="btn btn-primary" [disabled]="savingProfile() || profileForm.pristine">
                @if (savingProfile()) {
                  <span class="spinner-border spinner-border-sm me-1" aria-hidden="true"></span>
                }
                Kaydet
              </button>
            </form>
          </div>
        </div>
      </div>

      <div class="col-lg-6">
        <div class="card h-100">
          <div class="card-body">
            <h2 class="h6 mb-1">Şifre değiştir</h2>
            <p class="text-body-secondary small mb-3">Şifren değişince diğer cihazlardaki oturumların kapanır.</p>
            @if (passwordError(); as message) {
              <div class="alert alert-danger small py-2" role="alert">{{ message }}</div>
            }
            <form [formGroup]="passwordForm" (ngSubmit)="changePassword()" novalidate>
              <div class="mb-3">
                <label for="currentPassword" class="form-label">Mevcut şifre</label>
                <input id="currentPassword" type="password" class="form-control" formControlName="currentPassword"
                       autocomplete="current-password"
                       [class.is-invalid]="passwordForm.controls.currentPassword.touched && passwordForm.controls.currentPassword.invalid" />
                <app-field-error [control]="passwordForm.controls.currentPassword" />
              </div>
              <div class="mb-3">
                <label for="newPassword" class="form-label">Yeni şifre</label>
                <input id="newPassword" type="password" class="form-control" formControlName="newPassword"
                       autocomplete="new-password" aria-describedby="newPasswordHelp"
                       [class.is-invalid]="passwordForm.controls.newPassword.touched && passwordForm.controls.newPassword.invalid" />
                <app-field-error [control]="passwordForm.controls.newPassword" />
                <div id="newPasswordHelp" class="form-text">En az 8 karakter; en az bir harf ve bir rakam.</div>
              </div>
              <div class="mb-3">
                <label for="newPasswordConfirm" class="form-label">Yeni şifre (tekrar)</label>
                <input id="newPasswordConfirm" type="password" class="form-control" formControlName="newPasswordConfirm"
                       autocomplete="new-password"
                       [class.is-invalid]="passwordForm.controls.newPasswordConfirm.touched && passwordForm.controls.newPasswordConfirm.invalid" />
                <app-field-error [control]="passwordForm.controls.newPasswordConfirm" />
              </div>
              <button type="submit" class="btn btn-primary" [disabled]="changingPassword()">
                @if (changingPassword()) {
                  <span class="spinner-border spinner-border-sm me-1" aria-hidden="true"></span>
                }
                Şifreyi değiştir
              </button>
            </form>
          </div>
        </div>
      </div>

      <div class="col-12">
        <app-notification-preferences />
      </div>

      <div class="col-12">
        <div class="card border-danger-subtle" data-testid="close-account">
          <div class="card-body">
            <h2 class="h6 text-danger mb-1">Hesabı kapat</h2>
            <p class="text-body-secondary small mb-3">
              Hesabın pasifleşir, tüm oturumların kapanır ve tekrar giriş yapamazsın. Kayıtların silinmez.
              Gruplarda borcun ya da alacağın varsa önce bunları kapatman gerekir.
            </p>
            @if (closeError(); as error) {
              <div class="alert alert-danger small py-2 d-flex flex-wrap align-items-center gap-2" role="alert">
                <span class="me-auto">{{ error.message }}</span>
                @if (error.groups) {
                  <a class="btn btn-sm btn-outline-danger" routerLink="/groups">Gruplarıma git</a>
                }
              </div>
            }
            <div class="form-check mb-3">
              <input id="closeConfirm" type="checkbox" class="form-check-input" [formControl]="closeConfirm" />
              <label for="closeConfirm" class="form-check-label small">
                Hesabımın kapatılacağını ve bu hesapla tekrar giriş yapamayacağımı anlıyorum.
              </label>
            </div>
            <button type="button" class="btn btn-outline-danger" [disabled]="closing() || !closeConfirm.value" (click)="closeAccount()">
              @if (closing()) {
                <span class="spinner-border spinner-border-sm me-1" aria-hidden="true"></span>
              }
              Hesabımı kapat
            </button>
          </div>
        </div>
      </div>
    </div>
  `,
})
export class Profile {
  private readonly auth = inject(AuthService);
  private readonly profiles = inject(ProfileService);
  private readonly toast = inject(ToastService);
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly confirm = inject(ConfirmService);
  private readonly router = inject(Router);

  protected readonly user = this.auth.currentUser;
  protected readonly roleLabel = computed(() => (this.user()?.role === 'ADMIN' ? 'Yönetici' : 'Kullanıcı'));

  protected readonly profileForm = this.fb.group({
    firstName: [this.user()?.firstName ?? '', [Validators.required, Validators.maxLength(50)]],
    lastName: [this.user()?.lastName ?? '', [Validators.required, Validators.maxLength(50)]],
  });

  protected readonly passwordForm = this.fb.group(
    {
      currentPassword: ['', Validators.required],
      newPassword: ['', passwordValidators],
      newPasswordConfirm: ['', Validators.required],
    },
    { validators: matchFields('newPassword', 'newPasswordConfirm') },
  );

  protected readonly savingProfile = signal(false);
  protected readonly profileError = signal<string | null>(null);
  protected readonly changingPassword = signal(false);
  protected readonly passwordError = signal<string | null>(null);

  protected readonly closeConfirm = new FormControl(false, { nonNullable: true });
  protected readonly closing = signal(false);
  /** groups: borç/alacak engeli; "Gruplarıma git" bağlantısı gösterilir. */
  protected readonly closeError = signal<{ message: string; groups: boolean } | null>(null);

  protected saveProfile(): void {
    this.profileError.set(null);
    if (this.profileForm.invalid) {
      this.profileForm.markAllAsTouched();
      return;
    }
    this.savingProfile.set(true);
    const { firstName, lastName } = this.profileForm.getRawValue();

    this.profiles
      .updateProfile({ firstName: firstName.trim(), lastName: lastName.trim() })
      .pipe(finalize(() => this.savingProfile.set(false)))
      .subscribe({
        next: (user) => {
          this.profileForm.reset({ firstName: user.firstName, lastName: user.lastName });
          this.toast.success('Profilin güncellendi');
        },
        error: (error: unknown) => this.profileError.set(applyServerErrors(this.profileForm, error)),
      });
  }

  protected changePassword(): void {
    this.passwordError.set(null);
    if (this.passwordForm.invalid) {
      this.passwordForm.markAllAsTouched();
      return;
    }
    this.changingPassword.set(true);
    const { currentPassword, newPassword } = this.passwordForm.getRawValue();

    this.profiles
      .changePassword({ currentPassword, newPassword })
      .pipe(finalize(() => this.changingPassword.set(false)))
      .subscribe({
        next: () => {
          this.passwordForm.reset();
          this.toast.success('Şifren değiştirildi', 'Diğer cihazlardaki oturumların kapatıldı.');
        },
        // Mevcut şifre yanlış (400 CURRENT_PASSWORD_INVALID) veya yeni şifre eskisiyle aynı
        error: (error: unknown) =>
          this.passwordError.set(
            applyServerErrors(this.passwordForm, error, {
              CURRENT_PASSWORD_INVALID: 'currentPassword',
              PASSWORD_SAME_AS_OLD: 'newPassword',
            }),
          ),
      });
  }
  protected async closeAccount(): Promise<void> {
    if (this.closing()) {
      return;
    }
    const ok = await this.confirm.ask({
      title: 'Hesabın kapatılsın mı?',
      message: 'Tüm oturumların kapanacak ve bu hesapla tekrar giriş yapamayacaksın.',
      confirmText: 'Hesabımı kapat',
      danger: true,
    });
    if (!ok) {
      return;
    }
    this.closeError.set(null);
    this.closing.set(true);
    this.profiles
      .closeAccount()
      .pipe(finalize(() => this.closing.set(false)))
      .subscribe({
        next: () => {
          this.toast.success('Hesabın kapatıldı', 'Cüzdan Takip\'i kullandığın için teşekkürler.');
          void this.router.navigate(['/login'], { replaceUrl: true });
        },
        error: (error: unknown) => this.closeError.set(closeAccountError(error)),
      });
  }
}

/** Hesap kapatma hatası: bakiye engeli (422), group-service'e ulaşılamadı (503) ya da genel hata. */
function closeAccountError(error: unknown): { message: string; groups: boolean } {
  const body = apiErrorOf(error);
  if (body?.code === 'GROUP_BALANCE_NOT_ZERO') {
    return { message: body.message, groups: true };
  }
  if (body?.code === 'SERVICE_UNAVAILABLE') {
    return { message: 'Grup bakiyen şu an kontrol edilemedi; hesabın kapatılmadı. Birazdan tekrar dene.', groups: false };
  }
  return { message: describeHttpError(error).message, groups: false };
}
