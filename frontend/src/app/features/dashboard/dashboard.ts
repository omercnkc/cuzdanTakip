import { Component, inject, signal } from '@angular/core';
import { ApexOptions, ChartComponent } from 'ng-apexcharts';
import { ConfirmService } from '../../core/services/confirm.service';
import { ToastService } from '../../core/services/toast.service';
import { EmptyState } from '../../shared/components/empty-state/empty-state';
import { MoneyPipe } from '../../shared/pipes/money.pipe';
import { ServiceStatus, SystemStatusService } from './system-status.service';

/**
 * Faz 0 altyapı vitrini: servis durumu, tema, para formatı, grafik ve ortak bileşenler.
 * Faz 4'te gerçek dashboard (KPI'lar ve grafikler) ile değiştirilecek.
 */
@Component({
  selector: 'app-dashboard',
  imports: [ChartComponent, EmptyState, MoneyPipe],
  templateUrl: './dashboard.html',
})
export class Dashboard {
  private readonly statusService = inject(SystemStatusService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);

  protected readonly services = signal<ServiceStatus[] | null>(null);
  protected readonly checking = signal(false);

  protected readonly sample = { income: 42500, expense: 31874.35, net: 10625.65 };

  protected readonly chart: ApexOptions = {
    chart: { type: 'donut', height: 280, fontFamily: 'inherit' },
    series: [5200, 3100, 1850, 950, 640],
    labels: ['Kira', 'Market', 'Ulaşım', 'Faturalar', 'Eğlence'],
    colors: ['#8b5cf6', '#f97316', '#0ea5e9', '#eab308', '#ec4899'],
    legend: { position: 'bottom' },
    dataLabels: { enabled: false },
    plotOptions: { pie: { donut: { size: '65%' } } },
    tooltip: {
      y: { formatter: (v: number) => new MoneyPipe().transform(v) },
    },
  };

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
