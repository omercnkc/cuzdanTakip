import { DatePipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { EmptyState } from '../../../shared/components/empty-state/empty-state';
import { TODAY } from '../../../shared/date/date-range';
import { daysUntil } from '../../../shared/date/days';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { CategoriesService } from '../../categories/categories.service';
import { SubscriptionFormModal } from '../subscription-form-modal/subscription-form-modal';
import {
  CYCLE_LABELS,
  CYCLE_UNITS,
  relativeDay,
  STATUS_LABELS,
  Subscription,
  SubscriptionStatus,
} from '../subscription.models';
import { SubscriptionsService } from '../subscriptions.service';

type Tab = SubscriptionStatus | 'ALL';

const TABS: readonly { value: Tab; label: string }[] = [
  { value: 'ACTIVE', label: 'Aktif' },
  { value: 'PAUSED', label: 'Durdurulan' },
  { value: 'CANCELLED', label: 'İptal edilen' },
  { value: 'ALL', label: 'Tümü' },
];

/** Sonraki ödemeye bu kadar gün (ve daha az) kaldıysa rozet sarı. */
const SOON_DAYS = 3;

/**
 * Abonelikler ekranı (plan §14.2 #6). Tüm abonelikler tek istekle gelir; durum sekmesi ve arama bellekte
 * süzülür (plan §15). Seçili sekme ?status= query param'ında (varsayılan aktif). Aylık/yıllık toplamlar
 * backend'den gelir ve her zaman yalnızca aktif aboneliklerindir: sekme ve arama onları değiştirmez.
 */
@Component({
  selector: 'app-subscriptions-page',
  imports: [DatePipe, MoneyPipe, EmptyState, SubscriptionFormModal],
  templateUrl: './subscriptions-page.html',
  styles: `
    .sub-icon { width: 2.75rem; height: 2.75rem; flex: none; border-radius: .75rem; display: grid; place-items: center;
      font-size: 1.25rem; background: color-mix(in srgb, var(--cat-color) 14%, transparent);
      color: color-mix(in srgb, var(--cat-color) 75%, black); }
    .subscription-card.inactive .sub-icon { filter: grayscale(1); }
    .stat-value { font-size: 1.35rem; font-weight: 600; font-variant-numeric: tabular-nums; }
  `,
})
export class SubscriptionsPage {
  private readonly subscriptionsService = inject(SubscriptionsService);
  private readonly categoriesService = inject(CategoriesService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly router = inject(Router);
  private readonly today = inject(TODAY);

  /** ?status=PAUSED | CANCELLED | ALL; yoksa ya da geçersizse aktif sekmesi. */
  readonly status = input<string>();

  protected readonly tabs = TABS;
  protected readonly cycleLabels = CYCLE_LABELS;
  protected readonly cycleUnits = CYCLE_UNITS;
  protected readonly statusLabels = STATUS_LABELS;
  protected readonly activeTab = computed<Tab>(() => {
    const value = this.status();
    return TABS.some((t) => t.value === value) ? (value as Tab) : 'ACTIVE';
  });
  protected readonly search = signal('');

  /** undefined: kapalı · null: yeni · Subscription: düzenleme */
  protected readonly editing = signal<Subscription | null | undefined>(undefined);
  protected readonly busyId = signal<number | null>(null);

  private readonly resource = rxResource({ stream: () => this.subscriptionsService.list() });
  protected readonly loading = this.resource.isLoading;
  protected readonly loadFailed = computed(() => this.resource.status() === 'error');
  protected readonly summary = computed(() => (this.resource.hasValue() ? this.resource.value() : null));
  private readonly all = computed(() => this.summary()?.items ?? []);

  /** Form modalı için gider kategorileri (pasifler dahil: düzenlenen aboneliğin kategorisi pasif olabilir). */
  private readonly categoriesResource = rxResource({
    params: () => (this.editing() !== undefined ? true : undefined),
    stream: () => this.categoriesService.list('EXPENSE', true),
    defaultValue: [],
  });
  protected readonly categories = computed(() =>
    this.categoriesResource.hasValue() ? this.categoriesResource.value() : [],
  );

  protected readonly counts = computed(() => {
    const items = this.all();
    const count = (status: SubscriptionStatus) => items.filter((s) => s.status === status).length;
    return { ACTIVE: count('ACTIVE'), PAUSED: count('PAUSED'), CANCELLED: count('CANCELLED'), ALL: items.length };
  });

  protected readonly visible = computed(() => {
    const term = this.search().trim().toLocaleLowerCase('tr');
    const tab = this.activeTab();
    return this.all().filter(
      (s) =>
        (tab === 'ALL' || s.status === tab) &&
        (!term ||
          s.name.toLocaleLowerCase('tr').includes(term) ||
          s.category.name.toLocaleLowerCase('tr').includes(term)),
    );
  });

  protected selectTab(tab: Tab): void {
    void this.router.navigate([], { queryParams: { status: tab === 'ACTIVE' ? null : tab }, replaceUrl: true });
  }

  protected onSearch(event: Event): void {
    this.search.set((event.target as HTMLInputElement).value);
  }

  protected retry(): void {
    this.resource.reload();
  }

  protected nextPayment(subscription: Subscription): { label: string; soon: boolean } {
    const days = daysUntil(subscription.nextBillingDate, this.today());
    return { label: relativeDay(days), soon: days <= SOON_DAYS };
  }

  protected openCreate(): void {
    this.editing.set(null);
  }

  protected openEdit(subscription: Subscription): void {
    this.editing.set(subscription);
  }

  protected onSaved(): void {
    this.editing.set(undefined);
    this.resource.reload();
  }

  protected pause(subscription: Subscription): void {
    this.setStatus(subscription, 'PAUSED', `"${subscription.name}" durduruldu`);
  }

  protected resume(subscription: Subscription): void {
    this.setStatus(subscription, 'ACTIVE', `"${subscription.name}" devam ediyor`);
  }

  protected async cancel(subscription: Subscription): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Abonelik iptal edilsin mi?',
      message:
        `"${subscription.name}" için artık ödeme yazılmaz ve hatırlatma gelmez. İptal geri alınamaz; ` +
        'daha önce oluşan giderler kalır.',
      confirmText: 'İptal et',
      cancelText: 'Vazgeç',
      danger: true,
    });
    if (ok) {
      this.setStatus(subscription, 'CANCELLED', `"${subscription.name}" iptal edildi`);
    }
  }

  protected async remove(subscription: Subscription): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Abonelik silinsin mi?',
      message: `"${subscription.name}" listeden kaldırılacak. Daha önce oluşan giderler Giderler ekranında kalır.`,
      confirmText: 'Sil',
      danger: true,
    });
    if (!ok) {
      return;
    }
    this.busyId.set(subscription.id);
    this.subscriptionsService.delete(subscription.id).subscribe({
      next: () => {
        this.busyId.set(null);
        this.toast.success('Abonelik silindi');
        this.resource.reload();
      },
      error: () => this.busyId.set(null),
    });
  }

  /** Hata (ör. bitişi geçmiş aboneliği devam ettirmek, 422) ErrorInterceptor'ın toast'ında görünür. */
  private setStatus(subscription: Subscription, status: SubscriptionStatus, message: string): void {
    this.busyId.set(subscription.id);
    this.subscriptionsService.changeStatus(subscription.id, status).subscribe({
      next: () => {
        this.busyId.set(null);
        this.toast.success(message);
        this.resource.reload();
      },
      error: () => this.busyId.set(null),
    });
  }
}
