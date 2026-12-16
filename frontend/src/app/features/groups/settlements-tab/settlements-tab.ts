import { DatePipe } from '@angular/common';
import { HttpParams } from '@angular/common/http';
import { Component, computed, effect, inject, linkedSignal, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { PagedTable } from '../../../shared/components/paged-table/paged-table';
import { SortHeader } from '../../../shared/components/sort-header/sort-header';
import { createListQuery, enumField } from '../../../shared/list-query/list-query';
import { PageResponse } from '../../../shared/models/page-response.model';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { onChange } from '../../../shared/signals/on-change';
import { GroupDetailStore } from '../group-detail/group-detail.store';
import { Settlement, SETTLEMENT_STATUS_INFO, SETTLEMENT_STATUSES, SettlementStatus } from '../group.models';
import { GroupsService } from '../groups.service';

const PENDING_PARAMS = new HttpParams().set('status', 'PENDING').set('size', 100);

/**
 * Grup detayı › Ödemeler sekmesi (5.17): onayımı bekleyen ödemeler en üstte (Onayla/Reddet), altında
 * durum filtreli ödeme geçmişi. Onaylanan ödeme bakiyeye işlenir; başlıktaki bakiyem de yenilenir.
 */
@Component({
  selector: 'app-settlements-tab',
  imports: [DatePipe, MoneyPipe, PagedTable, SortHeader],
  templateUrl: './settlements-tab.html',
})
export class SettlementsTab {
  protected readonly store = inject(GroupDetailStore);
  private readonly groups = inject(GroupsService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);

  protected readonly query = createListQuery({
    fields: { status: enumField(SETTLEMENT_STATUSES) },
    // Backend SettlementService sıralama beyaz listesi
    sortable: ['createdAt', 'amount'],
    defaultSort: { field: 'createdAt', direction: 'desc' },
  });

  protected readonly statuses = SETTLEMENT_STATUSES;
  protected readonly statusInfo = SETTLEMENT_STATUS_INFO;
  protected readonly currency = computed(() => this.store.group()?.currency ?? 'TRY');
  protected readonly me = this.store.myUserId;

  private readonly listResource = rxResource({
    params: () => {
      const groupId = this.store.groupId();
      return groupId === null ? undefined : { groupId, params: this.query.toHttpParams() };
    },
    stream: ({ params }) => this.groups.settlements(params.groupId, params.params),
  });
  protected readonly data = linkedSignal<PageResponse<Settlement> | undefined, PageResponse<Settlement> | null>({
    source: () => (this.listResource.hasValue() ? this.listResource.value() : undefined),
    computation: (value, previous) => value ?? previous?.value ?? null,
  });
  protected readonly loading = this.listResource.isLoading;
  protected readonly loadFailed = computed(() => this.listResource.status() === 'error' && !this.data());

  private readonly pendingResource = rxResource({
    params: () => this.store.groupId() ?? undefined,
    stream: ({ params }) => this.groups.settlements(params, PENDING_PARAMS),
  });
  /** Onayımı bekleyenler: yalnızca alacaklıya canRespond=true gelir. */
  protected readonly awaitingMe = computed(() =>
    this.pendingResource.hasValue() ? this.pendingResource.value().content.filter((s) => s.canRespond) : [],
  );

  /** Yanıtlanan satırın düğmeleri istek bitene kadar pasif. */
  protected readonly respondingId = signal<number | null>(null);

  constructor() {
    // Store yenilenince (onaylanan ödeme ya da başka üyenin işlemi) geçmiş ve bekleyenler de tazelenir. Liste
    // query param'larıyla yüklenmeye devam eder; reload() aynı sayfa/filtreyi yeniden ister.
    onChange(this.store.version, () => {
      this.listResource.reload();
      this.pendingResource.reload();
    });
    effect(() => {
      const page = this.data();
      if (page && page.content.length === 0 && page.totalElements > 0 && page.page >= page.totalPages) {
        this.query.setPage(page.totalPages - 1);
      }
    });
  }

  protected setStatus(status: SettlementStatus | null): void {
    this.query.patch({ status });
  }

  protected retry(): void {
    this.listResource.reload();
  }

  protected direction(s: Settlement): string {
    const from = s.fromUserId === this.me() ? 'Sen' : s.fromName;
    const to = s.toUserId === this.me() ? 'sana' : s.toName;
    return `${from} → ${to}`;
  }

  protected async respond(s: Settlement, accept: boolean): Promise<void> {
    const groupId = this.store.groupId();
    if (groupId === null || this.respondingId() !== null) {
      return;
    }
    const amount = `${s.amount.toFixed(2).replace('.', ',')} ₺`;
    const ok = await this.confirm.ask(
      accept
        ? {
            title: 'Ödeme onaylansın mı?',
            message: `${s.fromName} sana ${amount} ödediğini bildirdi. Parayı aldıysan onayla; bakiyeler güncellenecek.`,
            confirmText: 'Onayla',
          }
        : {
            title: 'Ödeme reddedilsin mi?',
            message: `${s.fromName} adlı üyenin ${amount} ödeme bildirimi reddedilecek; bakiye değişmez.`,
            confirmText: 'Reddet',
            danger: true,
          },
    );
    if (!ok) {
      return;
    }
    this.respondingId.set(s.id);
    const call = accept ? this.groups.confirmSettlement(groupId, s.id) : this.groups.rejectSettlement(groupId, s.id);
    call.subscribe({
      next: () => {
        this.respondingId.set(null);
        this.toast.success(accept ? 'Ödeme onaylandı' : 'Ödeme reddedildi');
        this.refresh(accept);
      },
      // 409 SETTLEMENT_NOT_PENDING (başka sekmede yanıtlanmış): hata toast'ı genel interceptor'dan; liste tazelenir
      error: () => {
        this.respondingId.set(null);
        this.refresh(true);
      },
    });
  }

  /** Bakiye değiştiyse store turu her şeyi (başlık + bu sekme) tazeler; değişmediyse yalnızca bu sekme. */
  private refresh(balanceChanged: boolean): void {
    if (balanceChanged) {
      this.store.reload();
    } else {
      this.listResource.reload();
      this.pendingResource.reload();
    }
  }
}
