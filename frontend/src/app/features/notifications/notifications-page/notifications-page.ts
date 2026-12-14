import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, linkedSignal, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { catchError, EMPTY } from 'rxjs';
import { ToastService } from '../../../core/services/toast.service';
import { PagedTable } from '../../../shared/components/paged-table/paged-table';
import { createListQuery, enumField } from '../../../shared/list-query/list-query';
import { PageResponse } from '../../../shared/models/page-response.model';
import {
  AppNotification,
  NOTIFICATION_TYPE_META,
  NOTIFICATION_TYPES,
  notificationLink,
  NotificationType,
  relativeTime,
} from '../notification.models';
import { NotificationsService } from '../notifications.service';

type ReadStatus = 'unread' | 'read';

const STATUS_TABS: readonly { value: ReadStatus | null; label: string }[] = [
  { value: null, label: 'Tümü' },
  { value: 'unread', label: 'Okunmamış' },
  { value: 'read', label: 'Okunmuş' },
];

/**
 * Bildirimler ekranı (plan §14.2 #12, görev 6.13). Okunma durumu (?status=unread|read) ve tür (?type=BILL) filtresi
 * ile sayfa URL'de tutulur. Bildirime tıklanınca okundu yapılır ve refType/refId'ye göre ilgili sayfaya gidilir.
 * Okunmamış sayısı NotificationsService'teki signal'dedir: buradaki işlemler zil rozetine anında yansır.
 */
@Component({
  selector: 'app-notifications-page',
  imports: [DatePipe, PagedTable],
  templateUrl: './notifications-page.html',
  styles: `
    @import "styles/variables";
    .item { cursor: pointer; }
    .item.unread { background: rgba($primary, .04); }
    .item.unread .title { font-weight: 600; }
    .item:focus-visible { outline: 2px solid $primary; outline-offset: -2px; }
    .type-icon { width: 38px; height: 38px; flex-shrink: 0; border-radius: 50%; display: grid; place-items: center;
      background: #f1f5f9; }
    .unread-dot { width: 8px; height: 8px; flex-shrink: 0; border-radius: 50%; background: $primary; }
    .min-w-0 { min-width: 0; }
  `,
})
export class NotificationsPage {
  protected readonly notifications = inject(NotificationsService);
  private readonly toast = inject(ToastService);
  private readonly router = inject(Router);

  protected readonly statusTabs = STATUS_TABS;
  protected readonly types = NOTIFICATION_TYPES;
  protected readonly meta = NOTIFICATION_TYPE_META;

  protected readonly query = createListQuery({
    fields: { status: enumField<ReadStatus>(['unread', 'read']), type: enumField<NotificationType>(NOTIFICATION_TYPES) },
    // Backend sıralamayı yok sayar (her zaman en yeni önce); tek seçenek bu
    sortable: ['createdAt'],
    defaultSort: { field: 'createdAt', direction: 'desc' },
  });

  private readonly listResource = rxResource({
    params: () => {
      // URL'deki status=unread|read backend'e isRead=false|true olarak gider; sort gönderilmez
      const status = this.query.state().filters.status;
      const params = this.query.toHttpParams().delete('sort').delete('status');
      return status ? params.set('isRead', status === 'read') : params;
    },
    stream: ({ params }) => this.notifications.list(params),
  });

  /** Filtre/sayfa değişirken liste iskelete dönmesin: son başarılı yanıt tutulur. */
  protected readonly page = linkedSignal<PageResponse<AppNotification> | undefined, PageResponse<AppNotification> | null>({
    source: () => (this.listResource.hasValue() ? this.listResource.value() : undefined),
    computation: (value, previous) => value ?? previous?.value ?? null,
  });
  protected readonly loading = this.listResource.isLoading;
  protected readonly loadFailed = computed(() => this.listResource.status() === 'error' && !this.page());

  protected readonly emptyTitle = computed(() => {
    const { status, type } = this.query.state().filters;
    if (status === 'unread' && !type) return 'Okunmamış bildiriminiz yok';
    if (status || type) return 'Bu filtreye uyan bildirim yok';
    return 'Henüz bildiriminiz yok';
  });

  /** İşlemi süren bildirim: satırın düğmeleri kilitlenir (çift tıklama iki istek göndermesin). */
  protected readonly busyId = signal<number | null>(null);
  protected readonly markingAll = signal(false);

  constructor() {
    // Sayfa açılınca rozet de tazelensin (zil en son 30 sn önce sormuş olabilir)
    this.notifications.refreshUnreadCount().pipe(catchError(() => EMPTY)).subscribe();
    // Son sayfanın ötesi (ör. son kayıt silindi ya da okunmamış filtresinde okundu yapıldı) → son sayfa
    effect(() => {
      const p = this.page();
      if (p && p.content.length === 0 && p.totalElements > 0 && p.page >= p.totalPages) {
        this.query.setPage(p.totalPages - 1);
      }
    });
  }

  protected timeAgo(iso: string): string {
    return relativeTime(iso);
  }

  protected setStatus(status: ReadStatus | null): void {
    this.query.patch({ status });
  }

  protected setType(value: string): void {
    this.query.patch({ type: (value || null) as NotificationType | null });
  }

  protected retry(): void {
    this.listResource.reload();
  }

  /** Okunmamışsa okundu yapar; referansı varsa ilgili sayfaya gider, yoksa listede kalınır. */
  protected open(n: AppNotification): void {
    const link = notificationLink(n);
    if (!n.isRead) {
      this.notifications.markRead(n).pipe(catchError(() => EMPTY)).subscribe(() => {
        if (!link) this.listResource.reload();
      });
    }
    if (link) void this.router.navigateByUrl(link);
  }

  protected markRead(n: AppNotification, event: Event): void {
    event.stopPropagation();
    this.busyId.set(n.id);
    this.notifications.markRead(n).subscribe({
      next: () => {
        this.busyId.set(null);
        this.listResource.reload();
      },
      error: () => {
        this.busyId.set(null);
        this.toast.error('Bildirim okundu yapılamadı');
      },
    });
  }

  protected remove(n: AppNotification, event: Event): void {
    event.stopPropagation();
    this.busyId.set(n.id);
    this.notifications.delete(n).subscribe({
      next: () => {
        this.busyId.set(null);
        this.toast.success('Bildirim silindi');
        this.listResource.reload();
      },
      error: () => this.busyId.set(null),
    });
  }

  protected markAllRead(): void {
    this.markingAll.set(true);
    this.notifications.markAllRead().subscribe({
      next: (r) => {
        this.markingAll.set(false);
        this.toast.success(r.updated > 0 ? `${r.updated} bildirim okundu yapıldı` : 'Okunmamış bildirim yoktu');
        this.listResource.reload();
      },
      error: () => this.markingAll.set(false),
    });
  }
}
