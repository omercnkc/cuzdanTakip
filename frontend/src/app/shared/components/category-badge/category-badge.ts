import { Component, input } from '@angular/core';

/**
 * Kategori rozeti: kategorinin kendi ikonu ve rengiyle (renk backend'den #RRGGBB gelir).
 * Arka plan rengin açık tonu, yazı koyu tonudur (%55 renk + siyah): sarı gibi açık renklerde bile
 * yazı/zemin kontrastı WCAG AA sınırı olan 4.5:1'in üstünde kalır.
 *   <app-category-badge [name]="c.name" [icon]="c.icon" [color]="c.color" />
 */
@Component({
  selector: 'app-category-badge',
  host: { '[style.--cat-color]': 'color()' },
  template: `
    <span class="category-badge" [class.inactive]="inactive()" [title]="inactive() ? name() + ' (pasif)' : name()">
      <i class="bi {{ icon() }}" aria-hidden="true"></i>
      <span class="text-truncate">{{ name() }}</span>
    </span>
  `,
  styles: `
    :host { display: inline-flex; max-width: 100%; }
    .category-badge {
      display: inline-flex; align-items: center; gap: .35rem; max-width: 100%;
      padding: .2rem .55rem; border-radius: 999px; font-size: .8125rem; font-weight: 500; line-height: 1.4;
      background: color-mix(in srgb, var(--cat-color) 14%, transparent);
      color: color-mix(in srgb, var(--cat-color) 55%, black);
    }
    .category-badge.inactive { opacity: .6; text-decoration: line-through; }
  `,
})
export class CategoryBadge {
  readonly name = input.required<string>();
  readonly icon = input('bi-tag');
  readonly color = input('#6c757d');
  readonly inactive = input(false);
}
