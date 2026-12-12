import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { TODAY } from '../../../shared/date/date-range';
import { ReportsPage } from './reports-page';

registerLocaleData(localeTr);

const EMPTY_PIE = { keys: [], labels: [], series: [], colors: [], total: 0 };
const EMPTY_SERIES = { categories: [], series: [] };

describe('ReportsPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let router: Router;

  const el = () => harness.routeNativeElement as HTMLElement;
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const pending = (path: string): TestRequest[] => http.match((r) => r.url.endsWith(path));
  const param = (r: TestRequest, key: string) => r.request.params.get(key);
  /** Bekleyen bütün isteklere boş veriyle yanıt (grafikler boş durumda kalır; jsdom SVG çizemez). */
  const flushAll = () =>
    http.match(() => true).forEach((r) => r.flush(/distribution|payment-methods/.test(r.request.url) ? EMPTY_PIE : EMPTY_SERIES));
  const button = (label: string) => [...el().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent!.trim() === label)!;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'reports', component: ReportsPage }], withComponentInputBinding()),
        { provide: TODAY, useValue: () => new Date(2026, 11, 12) },
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('varsayılan: bu ay, gider, 12 ay; beş grafik isteği', async () => {
    await harness.navigateByUrl('/reports');
    await settle();

    const [distribution] = pending('/category-distribution');
    expect([param(distribution, 'startDate'), param(distribution, 'endDate'), param(distribution, 'type')])
      .toEqual(['2026-12-01', '2026-12-31', 'EXPENSE']);
    expect(param(pending('/payment-methods')[0], 'type')).toBe('EXPENSE');
    expect(param(pending('/monthly-trend')[0], 'months')).toBe('12');
    expect(param(pending('/daily-spending')[0], 'period')).toBe('2026-12');
    expect(param(pending('/budget-vs-actual')[0], 'period')).toBe('2026-12');
    flushAll();
    await settle();
    expect(el().querySelector('[data-testid=range-label]')!.textContent!.trim()).toBe('1 Aralık 2026 – 31 Aralık 2026');
  });

  it('URL\'deki aralık: aralık grafikleri o tarihlerle, ay grafikleri bitiş ayıyla; bilgi notu çıkar', async () => {
    await harness.navigateByUrl('/reports?startDate=2026-01-01&endDate=2026-06-30&type=INCOME');
    await settle();
    const [distribution] = pending('/category-distribution');
    expect([param(distribution, 'startDate'), param(distribution, 'endDate'), param(distribution, 'type')])
      .toEqual(['2026-01-01', '2026-06-30', 'INCOME']);
    expect(param(pending('/daily-spending')[0], 'period')).toBe('2026-06');
    flushAll();
    await settle();
    expect(el().textContent).toContain('seçili aralığın son ayı (Haziran 2026)');
    expect(el().querySelector<HTMLInputElement>('input[type=date]')!.value).toBe('2026-01-01');
  });

  it('hazır aralık seçilince URL değişir ve yalnızca aralığa bağlı grafikler yeniden istenir', async () => {
    await harness.navigateByUrl('/reports');
    await settle();
    flushAll();
    await settle();

    button('Geçen ay').click();
    await settle();
    expect(router.url).toBe('/reports?startDate=2026-11-01&endDate=2026-11-30');
    expect(pending('/category-distribution').length).toBe(1);
    expect(pending('/payment-methods').length).toBe(1);
    expect(pending('/daily-spending').length).toBe(1); // bitiş ayı değişti (Kasım)
    expect(pending('/budget-vs-actual').length).toBe(1);
    expect(pending('/monthly-trend').length).toBe(0); // trend aralıktan bağımsız
    flushAll();
  });

  it('tür ve ay sayısı: varsayılan URL\'ye yazılmaz; ay sayısı yalnızca trendi yeniden ister', async () => {
    await harness.navigateByUrl('/reports');
    await settle();
    flushAll();
    await settle();

    button('Gelir').click();
    await settle();
    expect(router.url).toBe('/reports?type=INCOME');
    expect(param(pending('/category-distribution')[0], 'type')).toBe('INCOME');
    flushAll();
    await settle();

    button('24 ay').click();
    await settle();
    expect(router.url).toBe('/reports?type=INCOME&months=24');
    expect(param(pending('/monthly-trend')[0], 'months')).toBe('24');
    expect(pending('/category-distribution').length).toBe(0);
    flushAll();
    await settle();

    button('Gider').click();
    await settle();
    expect(router.url).toBe('/reports?months=24');
    flushAll();
  });

  it('bozuk URL bu aya düşer ve 400 alacak istek atılmaz', async () => {
    await harness.navigateByUrl('/reports?startDate=2026-12-31&endDate=2026-01-01&months=99');
    await settle();
    const [distribution] = pending('/category-distribution');
    expect(param(distribution, 'startDate')).toBe('2026-12-01');
    expect(param(pending('/monthly-trend')[0], 'months')).toBe('12');
    flushAll();
  });
});
