import { Component, computed, effect, inject, input } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { BALANCE_CLASSES, BALANCE_LABELS, balanceTone } from '../group.models';
import { GroupDetailStore } from './group-detail.store';

interface Tab {
  path: string;
  label: string;
  icon: string;
  /** Henüz yapılmamış sekme: tıklanamaz, "yakında" olarak görünür. */
  soon?: boolean;
}

/** Plan §14.2 #11. Bakiyeler/Ödemeler 5.17'de, Üyeler/İstatistik 5.18'de açılır. */
const TABS: Tab[] = [
  { path: 'expenses', label: 'Harcamalar', icon: 'bi-receipt' },
  { path: 'balances', label: 'Bakiyeler', icon: 'bi-arrow-left-right', soon: true },
  { path: 'settlements', label: 'Ödemeler', icon: 'bi-cash-coin', soon: true },
  { path: 'members', label: 'Üyeler', icon: 'bi-people', soon: true },
  { path: 'stats', label: 'İstatistik', icon: 'bi-bar-chart', soon: true },
];

/**
 * Grup detayının kabuğu (/groups/:id): başlık (ad, açıklama, üye sayısı, bakiyem) ve sekmeler. Sekmeler çocuk
 * rotadır (/groups/5/expenses): her sekmenin filtreleri kendi query param'larında durur, link paylaşılabilir.
 * Grup ve üyeler {@link GroupDetailStore}'da tutulur; sekmeler aynı örneği kullanır.
 */
@Component({
  selector: 'app-group-detail-page',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, MoneyPipe],
  providers: [GroupDetailStore],
  templateUrl: './group-detail-page.html',
})
export class GroupDetailPage {
  protected readonly store = inject(GroupDetailStore);

  /** Route param (withComponentInputBinding): /groups/:id. */
  readonly id = input.required<string>();

  protected readonly tabs = TABS;
  protected readonly group = this.store.group;
  protected readonly tone = computed(() => balanceTone(this.group()?.myBalance ?? 0));
  protected readonly balanceLabel = computed(() => BALANCE_LABELS[this.tone()]);
  protected readonly balanceClass = computed(() => BALANCE_CLASSES[this.tone()]);

  /** 403/404: üye değil ya da grup yok → "bulunamadı"; diğer hatalar → tekrar dene. */
  protected readonly notFound = computed(() => {
    const error = this.store.groupError();
    return error instanceof HttpErrorResponse && (error.status === 403 || error.status === 404);
  });
  protected readonly loadFailed = computed(() => !!this.store.groupError() && !this.notFound());

  constructor() {
    effect(() => {
      const id = Number(this.id());
      this.store.groupId.set(Number.isInteger(id) && id > 0 ? id : null);
    });
  }
}
