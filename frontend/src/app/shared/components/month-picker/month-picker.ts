import { Component, computed, input, model, signal } from '@angular/core';
import { formatPeriod, shiftPeriod } from '../../date/month';

/**
 * Ay seçici: önceki / sonraki ay okları, ortada ay adı, başka bir aydayken "Bu ay" kısayolu.
 * type="month" kullanılmadı: Firefox ve masaüstü Safari desteklemiyor.
 *   <app-month-picker [(value)]="period" [current]="thisMonth" />
 */
@Component({
  selector: 'app-month-picker',
  template: `
    <div class="d-inline-flex align-items-center gap-1">
      <div class="btn-group" role="group" aria-label="Ay seçimi">
        <button type="button" class="btn btn-outline-secondary nudge-left" aria-label="Önceki ay" (click)="shift(-1)">
          <i class="bi bi-chevron-left" aria-hidden="true"></i>
        </button>
        <span class="btn btn-outline-secondary disabled text-body fw-medium month-label" aria-live="polite"
              data-testid="month-label">
          <!-- Tek elemanlı @for: track değeri (ay adı) değişince eski span silinip yenisi eklenir, yani her ay
               değişiminde animate.enter yeniden çalışır. Yön sınıfı son tıklanan oktan gelir. -->
          @for (text of [label()]; track text) {
            <span class="d-inline-block" [animate.enter]="enterClass()">{{ text }}</span>
          }
        </span>
        <button type="button" class="btn btn-outline-secondary nudge-right" aria-label="Sonraki ay" (click)="shift(1)">
          <i class="bi bi-chevron-right" aria-hidden="true"></i>
        </button>
      </div>
      @if (current() && value() !== current()) {
        <button type="button" class="btn btn-link btn-sm" (click)="goToCurrent()">Bu ay</button>
      }
    </div>
  `,
  styles: `
    .month-label { min-width: 9rem; opacity: 1; overflow: hidden; }
    // Oklar üzerine gelince gösterdikleri yöne 3 px kayar: "bu taraftaki aya gider" ipucu
    .nudge-left i, .nudge-right i { display: inline-block; transition: transform .25s cubic-bezier(.22, 1, .36, 1); }
    .nudge-left:hover i { transform: translateX(-4px); }
    .nudge-right:hover i { transform: translateX(4px); }
    // Ay adı tıklanan yönden kayarak gelir (sonraki ay sağdan, önceki ay soldan)
    .slide-from-right { animation: slide-in .45s cubic-bezier(.22, 1, .36, 1); --from: 110%; }
    .slide-from-left  { animation: slide-in .45s cubic-bezier(.22, 1, .36, 1); --from: -110%; }
    @keyframes slide-in { from { transform: translateX(var(--from)); opacity: 0; } }
    @media (prefers-reduced-motion: reduce) {
      .nudge-left i, .nudge-right i { transition: none; transform: none !important; }
      .slide-from-right, .slide-from-left { animation: none; }
    }
  `,
})
export class MonthPicker {
  /** "2026-12" */
  readonly value = model.required<string>();
  /** İçinde bulunulan ay; verilirse ondan uzaklaşınca "Bu ay" kısayolu çıkar. */
  readonly current = input<string | null>(null);

  protected readonly label = computed(() => formatPeriod(this.value()));
  /** Son geçişin yönü: +1 ileri, -1 geri, 0 henüz geçiş yok ya da değer dışarıdan değişti (animasyon yok). */
  private readonly direction = signal(0);
  protected readonly enterClass = computed(() =>
    this.direction() > 0 ? 'slide-from-right' : this.direction() < 0 ? 'slide-from-left' : '',
  );

  protected shift(months: number): void {
    this.direction.set(Math.sign(months));
    this.value.set(shiftPeriod(this.value(), months));
  }

  /** "Bu ay": hedef geçmişteyse soldan, gelecekteyse sağdan kayarak gelsin ("2026-12" > "2026-10" metin karşılaştırması da doğru). */
  protected goToCurrent(): void {
    const target = this.current()!;
    this.direction.set(target > this.value() ? 1 : -1);
    this.value.set(target);
  }
}
