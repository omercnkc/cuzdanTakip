import { Component, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { ConfirmService } from '../../core/services/confirm.service';
import { ToastService } from '../../core/services/toast.service';
import { AreaChart, BarChart, LineChart } from '../../shared/charts/axis-charts';
import { DonutChart } from '../../shared/charts/donut-chart';
import { EmptyState } from '../../shared/components/empty-state/empty-state';
import { MoneyPipe } from '../../shared/pipes/money.pipe';
import { ReportsService } from '../reports/reports.service';
import { ServiceStatus, SystemStatusService } from './system-status.service';

/**
 * Faz 0 altyapı vitrini: servis durumu, tema, para formatı, grafik ve ortak bileşenler.
 * Grafik bileşenleri (4.6) burada gerçek rapor verisiyle önizlenir; 4.7'de gerçek dashboard ile değiştirilecek.
 */
@Component({
  selector: 'app-dashboard',
  imports: [DonutChart, BarChart, LineChart, AreaChart, EmptyState, MoneyPipe],
  templateUrl: './dashboard.html',
})
export class Dashboard {
  private readonly statusService = inject(SystemStatusService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);

  protected readonly services = signal<ServiceStatus[] | null>(null);
  protected readonly checking = signal(false);

  protected readonly sample = { income: 42500, expense: 31874.35, net: 10625.65 };

  // ---------- Grafik önizlemesi (gerçek veri, bu ay) ----------
  private readonly reports = inject(ReportsService);
  private readonly router = inject(Router);

  protected readonly distribution = rxResource({ stream: () => this.reports.categoryDistribution() });
  protected readonly trend = rxResource({ stream: () => this.reports.monthlyTrend(6) });
  protected readonly daily = rxResource({ stream: () => this.reports.dailySpending() });
  protected readonly budgetVsActual = rxResource({ stream: () => this.reports.budgetVsActual() });

  /** Donut dilimine tıklayınca o kategorinin işlemleri. */
  protected openCategory(categoryId: string): void {
    this.router.navigate(['/expenses'], { queryParams: { categoryIds: categoryId } });
  }

  constructor() {
    this.refreshStatus();
  }

  protected refreshStatus(): void {
    this.checking.set(true);
    this.statusService.check().subscribe((result) => {
      this.services.set(result);
      this.checking.set(false);
    });
  }

  protected triggerError(): void {
    this.statusService.triggerError().subscribe({ error: () => undefined });
  }

  protected async askConfirm(): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Kaydı sil',
      message: 'Bu işlem geri alınamaz. Devam etmek istiyor musunuz?',
      confirmText: 'Sil',
      danger: true,
    });
    if (ok) {
      this.toast.success('Onaylandı (örnek işlem)');
    } else {
      this.toast.info('Vazgeçildi');
    }
  }

  protected onEmptyAction(): void {
    this.toast.info('Gelir ekleme Faz 2\'de gelecek');
  }
}
