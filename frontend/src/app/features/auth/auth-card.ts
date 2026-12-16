import { Component, input } from '@angular/core';

/** Giriş/kayıt ekranlarının ortak çerçevesi: ortalanmış kart ve marka başlığı. */
@Component({
  selector: 'app-auth-card',
  template: `
    <div class="auth-page d-flex align-items-center justify-content-center p-3">
      <div class="w-100" style="max-width: 420px">
        <div class="text-center mb-4">
          <img class="brand mx-auto mb-2 d-block" src="icons/logo-128.png" width="64" height="64" alt="">
          <div class="brand-name">Cüzdan Takip</div>
          <div class="brand-tagline">Kişisel bütçe ve ortak harcama</div>
        </div>
        <div class="card border-0 auth-card">
          <div class="card-body p-4">
            <h1 class="h4 mb-1">{{ title() }}</h1>
            @if (subtitle()) {
              <p class="text-body-secondary small mb-4">{{ subtitle() }}</p>
            }
            <ng-content />
          </div>
        </div>
        <div class="text-center small mt-3 auth-footer"><ng-content select="[footer]" /></div>
      </div>
    </div>
  `,
  styles: `
    @import "styles/variables";
    // Zemin: uygulamanın lacivert deri kabuğu (sidebar ile aynı renkler), üstte logonun renkli halkasından
    // gelen iki yumuşak ışık. Form beyaz bir kart olarak bu cüzdanın içinden çıkar.
    .auth-page {
      min-height: 100vh;
      background:
        radial-gradient(60rem 30rem at 15% -10%, rgba(#22c55e, .16), transparent 60%),
        radial-gradient(50rem 30rem at 100% 110%, rgba(#f59e0b, .12), transparent 60%),
        linear-gradient(180deg, $sidebar-bg 0%, $sidebar-bg-deep 100%);
    }
    // Logo görseli yanındaki "Cüzdan Takip" yazısıyla aynı şeyi söyler: alt="" (süs), ekran okuyucu ikinci kez okumaz
    .brand { width: 72px; height: 72px; border-radius: 18px; box-shadow: 0 12px 28px -8px rgba(0, 0, 0, .6); }
    .brand-name { color: #fff; font-weight: 700; font-size: 1.375rem; letter-spacing: -.02em; }
    .brand-tagline { color: $sidebar-color; font-size: .875rem; }
    .auth-card { border-radius: $border-radius-xl; box-shadow: 0 24px 48px -16px rgba(0, 0, 0, .55), 0 2px 6px rgba(0, 0, 0, .2); }
    .auth-card h1 { font-weight: 700; letter-spacing: -.025em; }
    // Kart dışındaki alt bağlantılar ("Hesabın yok mu? Kayıt ol") koyu zeminde açık renk
    .auth-footer { color: $sidebar-color; }
    .auth-footer ::ng-deep a { color: #c7c4ff; font-weight: 500; }
  `,
})
export class AuthCard {
  readonly title = input.required<string>();
  readonly subtitle = input<string>();
}
