import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MoneyPipe } from '../../shared/pipes/money.pipe';
import { GroupBalanceSummary } from './dashboard.models';

/**
 * Dashboard'daki "Ortak harcamalar" kartı (5.19, plan §14.2 #2): tüm gruplarımdaki toplam borç ve alacak.
 * Dört hal: yükleniyor (undefined), group-service'e ulaşılamadı (null, fail-open), hiç grup yok, özet.
 */
@Component({
  selector: 'app-group-summary-card',
  imports: [RouterLink, MoneyPipe],
  template: `
    <section class="card" aria-labelledby="dash-groups">
      <div class="card-header d-flex align-items-center justify-content-between">
        <h2 class="h6 mb-0" id="dash-groups"><i class="bi bi-people me-1" aria-hidden="true"></i>Ortak harcamalar</h2>
        <a class="small" routerLink="/groups">Gruplarım</a>
      </div>
      <div class="card-body">
        @if (summary() === undefined) {
          <div class="placeholder-glow" aria-hidden="true"><span class="placeholder col-6 rounded"></span></div>
        } @else if (summary() === null) {
          <div class="d-flex align-items-center gap-2 text-body-secondary small" data-testid="group-unavailable">
            <i class="bi bi-cloud-slash" aria-hidden="true"></i>
            Grup bilgileri şu an alınamadı; birazdan tekrar denenecek.
          </div>
        } @else if (summary()!.groupCount === 0) {
          <div class="d-flex flex-wrap align-items-center gap-2" data-testid="group-empty">
            <span class="small text-body-secondary me-auto">
              Henüz bir grupta değilsin. Ev, tatil ya da iş arkadaşlarınla ortak harcamaları paylaş.
            </span>
            <a class="btn btn-sm btn-outline-primary" routerLink="/groups">Grup oluştur ya da katıl</a>
          </div>
        } @else {
          @let s = summary()!;
          <div class="d-flex flex-wrap align-items-center gap-4">
            <div>
              <div class="small text-body-secondary">Borcum</div>
              <div class="fs-5 fw-semibold tabular-nums" [class.text-expense]="s.totalOwed > 0" data-testid="group-owed">
                {{ s.totalOwed | money }}
              </div>
            </div>
            <div>
              <div class="small text-body-secondary">Alacağım</div>
              <div class="fs-5 fw-semibold tabular-nums" [class.text-income]="s.totalReceivable > 0" data-testid="group-receivable">
                {{ s.totalReceivable | money }}
              </div>
            </div>
            <div class="ms-sm-auto text-sm-end">
              <div class="small text-body-secondary">{{ s.groupCount }} grupta net</div>
              <div class="fs-5 fw-semibold tabular-nums" data-testid="group-net"
                   [class.text-income]="net() > 0" [class.text-expense]="net() < 0">
                {{ net() | money: 'TRY' : true }}
              </div>
            </div>
          </div>
          @if (s.totalOwed > 0) {
            <div class="small text-body-secondary mt-2">
              <i class="bi bi-info-circle me-1" aria-hidden="true"></i>Borcunu ilgili grubun Bakiyeler sekmesinden ödeyebilirsin.
            </div>
          }
        }
      </div>
    </section>
  `,
})
export class GroupSummaryCard {
  /** undefined: dashboard yükleniyor · null: group-service'e ulaşılamadı. */
  readonly summary = input<GroupBalanceSummary | null | undefined>();

  /** Kuruş bazında hesap: 0.1 + 0.2 gibi kayan nokta artıkları "+0,00" yazdırmasın. */
  protected readonly net = computed(() => {
    const s = this.summary();
    return s ? (Math.round(s.totalReceivable * 100) - Math.round(s.totalOwed * 100)) / 100 : 0;
  });
}
