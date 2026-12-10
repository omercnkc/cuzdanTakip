import { Component, input } from '@angular/core';

/** Giriş/kayıt ekranlarının ortak çerçevesi: ortalanmış kart ve marka başlığı. */
@Component({
  selector: 'app-auth-card',
  template: `
    <div class="auth-page d-flex align-items-center justify-content-center p-3">
      <div class="w-100" style="max-width: 420px">
        <div class="text-center mb-4">
          <div class="brand mx-auto mb-2"><i class="bi bi-wallet2" aria-hidden="true"></i></div>
          <div class="fw-bold fs-5">Cüzdan Takip</div>
        </div>
        <div class="card border-0">
          <div class="card-body p-4">
            <h1 class="h4 mb-1">{{ title() }}</h1>
            @if (subtitle()) {
              <p class="text-body-secondary small mb-4">{{ subtitle() }}</p>
            }
            <ng-content />
          </div>
        </div>
        <div class="text-center small mt-3"><ng-content select="[footer]" /></div>
      </div>
    </div>
  `,
  styles: `
    @import "styles/variables";
    .auth-page { min-height: 100vh; background: linear-gradient(160deg, rgba($primary, .08), transparent 60%); }
    .brand { width: 48px; height: 48px; border-radius: 12px; display: grid; place-items: center;
      background: $primary; color: #fff; font-size: 1.4rem; }
  `,
})
export class AuthCard {
  readonly title = input.required<string>();
  readonly subtitle = input<string>();
}
