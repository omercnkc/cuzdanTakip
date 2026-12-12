import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ReportsService } from './reports.service';

describe('ReportsService', () => {
  const setup = () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    return { service: TestBed.inject(ReportsService), http: TestBed.inject(HttpTestingController) };
  };

  it('yalnızca dolu parametreleri gönderir', () => {
    const { service, http } = setup();
    service.categoryDistribution({ type: 'EXPENSE', startDate: '2026-12-01', endDate: undefined }).subscribe();
    const req = http.expectOne((r) => r.url.endsWith('/reports/category-distribution'));
    expect(req.request.params.keys()).toEqual(['type', 'startDate']);
    expect(req.request.params.get('startDate')).toBe('2026-12-01');

    service.monthlyTrend().subscribe();
    expect(http.expectOne((r) => r.url.endsWith('/reports/monthly-trend')).request.params.keys()).toEqual([]);

    service.dailySpending('2026-12').subscribe();
    expect(http.expectOne((r) => r.url.endsWith('/reports/daily-spending')).request.params.get('period')).toBe('2026-12');
    http.verify();
  });
});
