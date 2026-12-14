import { Directive, ElementRef, inject, OnDestroy } from '@angular/core';

const FOCUSABLE = [
  'a[href]', 'button:not([disabled])', 'input:not([disabled]):not([type=hidden])',
  'select:not([disabled])', 'textarea:not([disabled])', '[tabindex]:not([tabindex="-1"])',
].join(',');

/**
 * Pencere (modal) açıkken klavye odağını pencerenin içinde tutar, kapanınca açan öğeye geri verir.
 *   <div class="modal …" role="dialog" aria-modal="true" appFocusTrap>
 *
 * - Tab son öğeden sonra ilk öğeye, Shift+Tab ilk öğeden önce son öğeye döner (arka sayfaya kaçmaz).
 * - Pencere DOM'dan kalkınca (ngOnDestroy) odak, pencere açılmadan önce odakta olan öğeye döner:
 *   ör. "Sil" butonuna basıp vazgeçen klavye kullanıcısı aynı satırda kalır, sayfanın başına atılmaz.
 * İlk odağı (ilk alana) her pencere kendisi verir; bu yönerge yalnızca içeride tutar ve geri verir.
 */
@Directive({
  selector: '[appFocusTrap]',
  host: { '(keydown.tab)': 'trap($event, false)', '(keydown.shift.tab)': 'trap($event, true)' },
})
export class FocusTrap implements OnDestroy {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  /** Yönerge oluştuğu an odakta olan öğe = pencereyi açan buton. */
  private readonly opener = document.activeElement as HTMLElement | null;

  protected trap(event: Event, backwards: boolean): void {
    const items = [...this.host.querySelectorAll<HTMLElement>(FOCUSABLE)].filter((el) => el.offsetParent !== null);
    if (items.length === 0) {
      event.preventDefault();
      return;
    }
    const first = items[0];
    const last = items[items.length - 1];
    const active = document.activeElement;
    // Odak pencerenin dışındaysa ya da uçtaysa diğer uca sar
    if (backwards && (active === first || !this.host.contains(active))) {
      event.preventDefault();
      last.focus();
    } else if (!backwards && (active === last || !this.host.contains(active))) {
      event.preventDefault();
      first.focus();
    }
  }

  ngOnDestroy(): void {
    // Açan öğe hâlâ sayfadaysa (satır silinmediyse) odağı ona geri ver
    if (this.opener?.isConnected && this.opener !== document.body) {
      this.opener.focus();
    }
  }
}
