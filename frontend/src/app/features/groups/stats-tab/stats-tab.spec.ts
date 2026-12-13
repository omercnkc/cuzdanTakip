import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { Component, LOCALE_ID, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService } from '../../../core/auth/auth.service';
import { DonutChart } from '../../../shared/charts/donut-chart';
import { GroupDetailPage } from '../group-detail/group-detail-page';
import { Group } from '../group.models';
import { resolveGroupRange, StatsTab } from './stats-tab';

registerLocaleData(localeTr);

@Component({ template: 'harcamalar' })
class ExpensesStub {}

const group = { id: 5, name: 'Ev', description: null, status: 'ACTIVE', currency: 'TRY', myRole: 'MEMBER', memberCount: 2, myBalance: 0 } as Group;
const EMPTY_PIE = { keys: [], labels: [], series: [], colors: [], total: 0 };
const EMPTY_SERIES = { categories: [], series: [] };

describe('StatsTab', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let router: Router;

  const el = () => harness.routeNativeElement as HTMLElement;
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const pending = (path: string): TestRequest[] => http.match((r) => r.url === `/api/groups/5/reports/${path}`);
  const flushReports = () =>
    http.match((r) => r.url.includes('/reports/')).forEach((r) => r.flush(r.request.url.endsWith('distribution') ? EMPTY_PIE : EMPTY_SERIES));
  const button = (label: string) => [...el().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent!.trim() === label)!;
  const open = async (url: string) => {
    await harness.navigateByUrl(url);
    await settle();
    http.expectOne('/api/groups/5').flush(group);
    http.expectOne('/api/groups/5/members').flush([]);
    await settle();
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(
          [
            {
              path: 'groups/:id',
              component: GroupDetailPage,
              children: [
                { path: 'stats', component: StatsTab },
                { path: 'expenses', component: ExpensesStub },
              ],
            },
          ],
          withComponentInputBinding(),
        ),
        { provide: AuthService, useValue: { currentUser: signal({ id: 1 }) } },
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('resolveGroupRange: geçerli aralık ya da tüm zamanlar', () => {
    expect(resolveGroupRange('2026-01-01', '2026-06-30')).toEqual({ startDate: '2026-01-01', endDate: '2026-06-30' });
    expect(resolveGroupRange('2026-06-30', '2026-01-01')).toEqual({ startDate: null, endDate: null });
    expect(resolveGroupRange('2026-01-01', undefined)).toEqual({ startDate: null, endDate: null });
    expect(resolveGroupRange('bozuk', '2026-01-01')).toEqual({ startDate: null, endDate: null });
  });

  it('varsayılan: tüm zamanlar (aralıksız istek) ve 12 aylık trend', async () => {
    await open('/groups/5/stats');
    const [distribution] = pending('category-distribution');
    expect(distribution.request.params.keys()).toEqual([]);
    expect(pending('member-contribution')[0].request.params.keys()).toEqual([]);
    expect(pending('monthly-trend')[0].request.params.get('months')).toBe('12');
    flushReports();
    await settle();
    expect(button('Tüm zamanlar').classList).toContain('btn-secondary');
    expect(button('12 ay').classList).toContain('active');
  });

  it('URL aralığı iki grafiğe gider; ay seçimi URL\'e yazılır, yalnız trend yeniden istenir', async () => {
    await open('/groups/5/stats?startDate=2026-01-01&endDate=2026-06-30');
    expect(pending('category-distribution')[0].request.params.get('startDate')).toBe('2026-01-01');
    expect(pending('member-contribution')[0].request.params.get('endDate')).toBe('2026-06-30');
    flushReports();
    await settle();

    button('6 ay').click();
    await settle();
    expect(router.url).toBe('/groups/5/stats?startDate=2026-01-01&endDate=2026-06-30&months=6');
    expect(pending('category-distribution')).toEqual([]);
    const [trend] = pending('monthly-trend');
    expect(trend.request.params.get('months')).toBe('6');
    trend.flush(EMPTY_SERIES);
    await settle();

    button('Tüm zamanlar').click();
    await settle();
    expect(router.url).toBe('/groups/5/stats?months=6');
    flushReports();
  });

  it('dilime tıklayınca Harcamalar sekmesi o kategoriyle açılır', async () => {
    await open('/groups/5/stats?startDate=2026-01-01&endDate=2026-06-30');
    flushReports();
    await settle();
    harness.fixture.debugElement.query(By.directive(DonutChart)).componentInstance.sliceClick.emit('FOOD');
    await settle();
    expect(router.url).toBe('/groups/5/expenses?category=FOOD&startDate=2026-01-01&endDate=2026-06-30');
  });
});
