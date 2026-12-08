import { inject, Injectable } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';
import { LayoutService } from './layout.service';

const APP_NAME = 'Cüzdan Takip';

/** Rotadaki `title` değerini hem tarayıcı sekmesine ("Gelirler | Cüzdan Takip") hem üst bara yazar. */
@Injectable({ providedIn: 'root' })
export class AppTitleStrategy extends TitleStrategy {
  private readonly title = inject(Title);
  private readonly layout = inject(LayoutService);

  override updateTitle(snapshot: RouterStateSnapshot): void {
    const pageTitle = this.buildTitle(snapshot) ?? '';
    this.layout.pageTitle.set(pageTitle);
    this.title.setTitle(pageTitle ? `${pageTitle} | ${APP_NAME}` : APP_NAME);
  }
}
