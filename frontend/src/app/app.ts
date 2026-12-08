import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { ConfirmModal } from './shared/components/confirm-modal/confirm-modal';
import { LoadingBar } from './shared/components/loading-bar/loading-bar';
import { ToastContainer } from './shared/components/toast-container/toast-container';

/** Uygulama kökü: sayfalar + uygulama genelinde tek kopya olan bileşenler (yükleniyor, toast, onay). */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, LoadingBar, ToastContainer, ConfirmModal],
  template: `
    <app-loading-bar />
    <router-outlet />
    <app-toast-container />
    <app-confirm-modal />
  `,
})
export class App {}
