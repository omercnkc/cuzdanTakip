import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { PieChartData, SeriesChartData } from '../../shared/charts/chart.models';
import { TransactionType } from '../transactions/transaction.models';

const URL = `${environment.apiUrl}/reports`;

/** Tarih aralığı "2026-12-01" biçiminde; verilmezse backend bu ayı kullanır. */
export interface ReportRange {
  type?: TransactionType;
  startDate?: string;
  endDate?: string;
}

/** Yalnızca dolu parametreleri ekler (?type=&startDate= gibi boş değerler backend'de 400 olur). */
function params(values: Record<string, string | number | undefined>): HttpParams {
  return Object.entries(values).reduce(
    (acc, [key, value]) => (value === undefined || value === '' ? acc : acc.set(key, value)),
    new HttpParams(),
  );
}

/** budget-service /api/reports: yanıtlar ApexCharts biçiminde, doğrudan grafik bileşenlerine verilir. */
@Injectable({ providedIn: 'root' })
export class ReportsService {
  private readonly http = inject(HttpClient);

  /** Donut: kategori başına toplam (varsayılan EXPENSE, bu ay). */
  categoryDistribution(range: ReportRange = {}): Observable<PieChartData> {
    return this.http.get<PieChartData>(`${URL}/category-distribution`, { params: params({ ...range }) });
  }

  /** Sütun/çizgi: son N ay gelir ve gider (varsayılan 12, en fazla 24); boş aylar 0. */
  monthlyTrend(months?: number): Observable<SeriesChartData> {
    return this.http.get<SeriesChartData>(`${URL}/monthly-trend`, { params: params({ months }) });
  }

  /** Alan: ayın her günü için gider; gelecek günler null. */
  dailySpending(period?: string): Observable<SeriesChartData> {
    return this.http.get<SeriesChartData>(`${URL}/daily-spending`, { params: params({ period }) });
  }

  /** Yatay sütun: kategori bütçesi başına Limit ve Gerçekleşen. */
  budgetVsActual(period?: string): Observable<SeriesChartData> {
    return this.http.get<SeriesChartData>(`${URL}/budget-vs-actual`, { params: params({ period }) });
  }

  /** Donut: aktif aboneliklerin aylığa çevrilmiş maliyeti. */
  subscriptionsBreakdown(): Observable<PieChartData> {
    return this.http.get<PieChartData>(`${URL}/subscriptions-breakdown`);
  }

  /** Donut: ödeme yöntemi başına toplam. */
  paymentMethods(range: ReportRange = {}): Observable<PieChartData> {
    return this.http.get<PieChartData>(`${URL}/payment-methods`, { params: params({ ...range }) });
  }
}
