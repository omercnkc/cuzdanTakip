import { Directive, DOCUMENT, ElementRef, inject, Renderer2 } from '@angular/core';

/**
 * Dalga (ripple) efekti: tıklanan noktadan dışa doğru büyüyüp sönen bir halka.
 *
 *   <button class="btn btn-outline-success" appRipple>Gelir ekle</button>
 *
 * Nasıl çalışır: `pointerdown` olayında tıklama noktası düğmenin sol üst köşesine göre hesaplanır, oraya bir
 * <span class="ripple-wave"> eklenir. Dalganın büyümesi CSS @keyframes ile (styles.scss → `ripple-grow`);
 * animasyon bitince (`animationend`) span DOM'dan silinir, art arda tıklamada dalgalar birikmez.
 * Span dinamik eklendiği için Angular'ın bileşen stilleri ona ulaşmaz; stil bu yüzden global dosyada.
 * Kullanıcı işletim sisteminde "hareketi azalt" seçtiyse hiç dalga üretilmez.
 */
@Directive({
  selector: '[appRipple]',
  host: {
    class: 'ripple-host',
    '(pointerdown)': 'spawn($event)',
  },
})
export class Ripple {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly renderer = inject(Renderer2);
  private readonly reducedMotion = inject(DOCUMENT).defaultView?.matchMedia?.('(prefers-reduced-motion: reduce)');

  protected spawn(event: PointerEvent): void {
    if (this.reducedMotion?.matches) return;

    const el = this.host.nativeElement;
    const rect = el.getBoundingClientRect();
    // Dalga çapı: düğmenin en uzak köşesine yetecek kadar (köşegen × 2), böylece her yerden tıklansa dolar
    const size = Math.hypot(rect.width, rect.height) * 2;

    const wave = this.renderer.createElement('span') as HTMLSpanElement;
    this.renderer.addClass(wave, 'ripple-wave');
    this.renderer.setStyle(wave, 'width', `${size}px`);
    this.renderer.setStyle(wave, 'height', `${size}px`);
    // Klavyeyle (Enter/Boşluk) tetiklenen pointer olayında koordinat yoktur: dalga ortadan çıksın
    const x = event.clientX ? event.clientX - rect.left : rect.width / 2;
    const y = event.clientY ? event.clientY - rect.top : rect.height / 2;
    this.renderer.setStyle(wave, 'left', `${x - size / 2}px`);
    this.renderer.setStyle(wave, 'top', `${y - size / 2}px`);

    this.renderer.appendChild(el, wave);
    const remove = this.renderer.listen(wave, 'animationend', () => {
      remove();
      this.renderer.removeChild(el, wave);
    });
  }
}
