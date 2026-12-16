import { onChange } from '../../../shared/signals/on-change';
import { Component, DestroyRef, DOCUMENT, ElementRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { catchError, distinctUntilChanged, EMPTY, exhaustMap, fromEvent, interval, map, startWith, switchMap } from 'rxjs';
import {
  AppNotification,
  badgeText,
  NOTIFICATION_TYPE_META,
  notificationLink,
  relativeTime,
} from '../../../features/notifications/notification.models';
import { NotificationsService } from '../../../features/notifications/notifications.service';

/** Yoklama aralığı (plan §14.2: 30 sn). */
export const UNREAD_POLL_MS = 30_000;
/** Açılır menüde gösterilen bildirim sayısı. */
export const BELL_MENU_SIZE = 5;

/**
 * Üst bardaki bildirim zili (6.12): okunmamış sayısı rozeti, 30 sn'de bir yoklanır. Sekme arka plandayken
 * (document.hidden) yoklama durur, sekmeye dönülünce hemen bir kez sorulup yeniden başlar. Tıklanınca son 5 bildirim
 * açılır; bildirime tıklamak onu okundu yapar ve ilgili sayfaya götürür.
 */
@Component({
  selector: 'app-notification-bell',
  imports: [RouterLink],
  host: {
    class: 'dropdown',
    '(document:click)': 'closeOnOutsideClick($event)',
    '(document:keydown.escape)': 'open.set(false)',
  },
  template: `
    <button type="button" class="btn btn-light position-relative bell-btn" aria-haspopup="true"
            [attr.aria-expanded]="open()" [attr.aria-label]="ariaLabel()" (click)="toggle()">
      <i class="bi bi-bell fs-5 bell-icon" [class.ringing]="ringing()" (animationend)="ringing.set(false)"
         aria-hidden="true"></i>
      @if (notifications.unreadCount() > 0) {
        <span class="badge rounded-pill bg-danger unread-badge" animate.enter="badge-pop" aria-hidden="true">{{ badge() }}</span>
      }
    </button>

    @if (open()) {
      <div class="dropdown-menu dropdown-menu-end show mt-1 p-0 bell-menu" role="dialog" aria-label="Son bildirimler"
           animate.enter="menu-enter" animate.leave="menu-leave">
        <div class="d-flex align-items-center justify-content-between px-3 py-2 border-bottom">
          <span class="fw-semibold">Bildirimler</span>
          @if (notifications.unreadCount() > 0) {
            <button type="button" class="btn btn-link btn-sm p-0 text-decoration-none mark-all"
                    [disabled]="markingAll()" (click)="markAllRead()">
              Tümünü okundu yap
            </button>
          }
        </div>

        @if (loading()) {
          <div class="p-4 text-center text-body-secondary small">
            <span class="spinner-border spinner-border-sm me-2" aria-hidden="true"></span>Yükleniyor…
          </div>
        } @else if (error()) {
          <div class="p-3 text-center small">
            <div class="text-danger mb-2">Bildirimler yüklenemedi.</div>
            <button type="button" class="btn btn-outline-secondary btn-sm" (click)="loadLatest()">Tekrar dene</button>
          </div>
        } @else if (items().length === 0) {
          <div class="p-4 text-center text-body-secondary small empty">
            <i class="bi bi-bell-slash d-block fs-4 mb-1" aria-hidden="true"></i>Henüz bildiriminiz yok.
          </div>
        } @else {
          <ul class="list-unstyled mb-0 items">
            @for (n of items(); track n.id) {
              <li>
                <button type="button" class="dropdown-item d-flex gap-2 py-2 item" [class.unread]="!n.isRead"
                        (click)="openNotification(n)">
                  <span class="type-icon text-{{ meta[n.type].tone }}" aria-hidden="true">
                    <i class="bi {{ meta[n.type].icon }}"></i>
                  </span>
                  <span class="flex-grow-1 min-w-0">
                    <span class="d-block text-truncate title">{{ n.title }}</span>
                    <span class="d-block small text-body-secondary message">{{ n.message }}</span>
                    <span class="d-block small text-body-tertiary">{{ timeAgo(n.createdAt) }}</span>
                  </span>
                  @if (!n.isRead) {
                    <span class="unread-dot" aria-label="Okunmadı"></span>
                  }
                </button>
              </li>
            }
          </ul>
        }

        <div class="border-top text-center">
          <a class="d-block py-2 small text-decoration-none" routerLink="/notifications" (click)="open.set(false)">
            Tüm bildirimleri gör
          </a>
        </div>
      </div>
    }
  `,
  styles: `
    @import "styles/variables";
    :host { position: relative; }
    // Zil düğmesi kullanıcı düğmesiyle aynı dilde: yuvarlak, beyaz, ince gölge
    .bell-btn { width: 42px; height: 42px; padding: 0; border-radius: 50%; display: grid; place-items: center;
      box-shadow: $box-shadow-sm; }
    .unread-badge { position: absolute; top: 2px; right: 0; transform: translateX(25%);
      font-size: .65rem; min-width: 1.2rem; }
    .bell-menu { position: absolute; right: 0; left: auto; width: 360px; max-width: calc(100vw - 1.5rem); }
    // Zil çalması: yeni bildirim gelince ikon üst noktasından (sapından) asılı gibi sağa sola sallanır.
    // Sınıf takılınca @keyframes bir kez oynar; (animationend) sınıfı söker, sonraki bildirimde yeniden oynar.
    .bell-icon { display: inline-block; transform-origin: 50% 2px; }
    .bell-icon.ringing { animation: bell-ring .9s cubic-bezier(.36, .07, .19, .97); }
    // Fareyle üzerine gelince de kısa bir çalma: yeni bildirim beklemeden animasyon görülebilsin
    .bell-btn:hover .bell-icon:not(.ringing) { animation: bell-ring .7s cubic-bezier(.36, .07, .19, .97); }
    @keyframes bell-ring {
      0%, 100% { transform: rotate(0); }
      10% { transform: rotate(16deg); }
      25% { transform: rotate(-14deg); }
      40% { transform: rotate(10deg); }
      55% { transform: rotate(-7deg); }
      70% { transform: rotate(4deg); }
      85% { transform: rotate(-2deg); }
    }
    // Rozet ilk belirdiğinde (0 → 1 okunmamış) Angular animate.enter ile "pop": küçükten büyüyüp oturur
    .badge-pop { animation: badge-pop .45s cubic-bezier(.34, 1.56, .64, 1); }
    @keyframes badge-pop { from { transform: translateX(25%) scale(0); } }
    @media (prefers-reduced-motion: reduce) { .bell-icon.ringing, .bell-btn:hover .bell-icon, .badge-pop { animation: none; } }
    .items { max-height: 420px; overflow-y: auto; }
    .item { white-space: normal; align-items: flex-start; }
    .item.unread { background: rgba($primary, .05); }
    .item.unread .title { font-weight: 600; }
    .message { display: -webkit-box !important; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
    .type-icon { width: 32px; height: 32px; flex-shrink: 0; border-radius: 50%; display: grid; place-items: center;
      background: $body-bg; }
    .unread-dot { width: 8px; height: 8px; flex-shrink: 0; margin-top: .4rem; border-radius: 50%; background: $primary; }
    .min-w-0 { min-width: 0; }
  `,
})
export class NotificationBell {
  protected readonly notifications = inject(NotificationsService);
  private readonly router = inject(Router);
  private readonly host = inject(ElementRef<HTMLElement>);
  private readonly document = inject(DOCUMENT);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly meta = NOTIFICATION_TYPE_META;
  protected readonly open = signal(false);
  protected readonly items = signal<AppNotification[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal(false);
  protected readonly markingAll = signal(false);
  /** true iken zil sallanır; animasyon bitince şablondaki (animationend) false yapar. */
  protected readonly ringing = signal(false);

  constructor() {
    // Sunucudaki okunmamış sayısı arttıkça (başkası bir şey yaptı) zil çalsın. onChange ilk değeri atlar:
    // sayfa açılışındaki ilk yanıt zili çaldırmaz.
    onChange(this.notifications.unreadIncreases, () => this.ringing.set(true));

    // Görünürlük değişince: görünürse hemen sor ve 30 sn'de bir tekrarla, gizliyse durdur (switchMap öncekini iptal eder).
    // exhaustMap: yavaş bir yanıt beklenirken yeni istek üst üste binmez. Hata yoklamayı öldürmez, sadece o tur atlanır.
    fromEvent(this.document, 'visibilitychange')
      .pipe(
        startWith(null),
        map(() => !this.document.hidden),
        distinctUntilChanged(),
        switchMap((visible) => (visible ? interval(UNREAD_POLL_MS).pipe(startWith(0)) : EMPTY)),
        exhaustMap(() => this.notifications.refreshUnreadCount().pipe(catchError(() => EMPTY))),
        takeUntilDestroyed(),
      )
      .subscribe();
  }

  protected badge(): string {
    return badgeText(this.notifications.unreadCount());
  }

  protected ariaLabel(): string {
    const count = this.notifications.unreadCount();
    return count > 0 ? `Bildirimler, ${count} okunmamış` : 'Bildirimler';
  }

  protected timeAgo(iso: string): string {
    return relativeTime(iso);
  }

  protected toggle(): void {
    const next = !this.open();
    this.open.set(next);
    if (next) {
      this.loadLatest();
      // Menü açılınca sayı da tazelensin (son yoklamadan beri yeni bildirim gelmiş olabilir)
      this.notifications.refreshUnreadCount().pipe(catchError(() => EMPTY), takeUntilDestroyed(this.destroyRef)).subscribe();
    }
  }

  protected loadLatest(): void {
    this.loading.set(true);
    this.error.set(false);
    this.notifications
      .latest(BELL_MENU_SIZE)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (items) => {
          this.items.set(items);
          this.loading.set(false);
        },
        error: () => {
          this.error.set(true);
          this.loading.set(false);
        },
      });
  }

  /** Okunmamışsa okundu yapar (hata olsa da yönlendirme yapılır), referansı varsa ilgili sayfaya gider. */
  protected openNotification(n: AppNotification): void {
    if (!n.isRead) {
      this.notifications.markRead(n).pipe(catchError(() => EMPTY)).subscribe();
      this.items.update((list) => list.map((x) => (x.id === n.id ? { ...x, isRead: true } : x)));
    }
    this.open.set(false);
    const link = notificationLink(n);
    if (link) void this.router.navigateByUrl(link);
  }

  protected markAllRead(): void {
    this.markingAll.set(true);
    this.notifications
      .markAllRead()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.items.update((list) => list.map((x) => ({ ...x, isRead: true })));
          this.markingAll.set(false);
        },
        error: () => this.markingAll.set(false),
      });
  }

  protected closeOnOutsideClick(event: MouseEvent): void {
    if (this.open() && !this.host.nativeElement.contains(event.target as Node)) {
      this.open.set(false);
    }
  }
}
