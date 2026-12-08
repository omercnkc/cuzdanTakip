import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-not-found',
  imports: [RouterLink],
  template: `
    <div class="min-vh-100 d-flex align-items-center justify-content-center p-4">
      <div class="text-center">
        <div class="display-1 fw-bold text-primary">404</div>
        <h1 class="h4 mb-2">Sayfa bulunamadı</h1>
        <p class="text-body-secondary mb-4">Aradığın sayfa taşınmış ya da hiç var olmamış olabilir.</p>
        <a routerLink="/dashboard" class="btn btn-primary">
          <i class="bi bi-house me-1" aria-hidden="true"></i>Ana sayfaya dön
        </a>
      </div>
    </div>
  `,
})
export class NotFound {}
