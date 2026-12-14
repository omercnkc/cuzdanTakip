import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ToastService } from '../../../core/services/toast.service';
import { NotificationPreferences } from '../notification.models';
import { NotificationPreferencesCard } from './notification-preferences';

const URL = '/api/notifications/preferences';
const defaults: NotificationPreferences = {
  emailEnabled: true, budgetAlerts: true, subscriptionReminders: true,
  billReminders: false, groupUpdates: true, debtReminders: true,
};

describe('NotificationPreferencesCard', () => {
  let fixture: ComponentFixture<NotificationPreferencesCard>;
  let http: HttpTestingController;
  let toast: ToastService;

  const el = () => fixture.nativeElement as HTMLElement;
  const toggle = (key: keyof NotificationPreferences) => el().querySelector<HTMLInputElement>(`#pref-${key}`)!;
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const load = async (prefs = defaults) => {
    await settle();
    http.expectOne(URL).flush(prefs);
    await settle();
  };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    toast = TestBed.inject(ToastService);
    fixture = TestBed.createComponent(NotificationPreferencesCard);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('altı düğmeyi sunucudaki değerlerle gösterir', async () => {
    await load();
    const switches = el().querySelectorAll<HTMLInputElement>('input[role=switch]');
    expect(switches.length).toBe(6);
    expect(toggle('budgetAlerts').checked).toBe(true);
    expect(toggle('billReminders').checked).toBe(false);
    expect(el().querySelector('label[for=pref-groupUpdates]')!.textContent).toContain('Grup hareketleri');
    expect(el().textContent).toContain('Sistem duyuruları ve aylık özet her zaman gelir');
  });

  it('düğme değişince altı alanın hepsiyle PUT gönderilir, kayıt sürerken düğmeler kilitli', async () => {
    await load();
    const success = vi.spyOn(toast, 'success');

    toggle('groupUpdates').click();
    await settle();
    const req = http.expectOne(URL);
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ ...defaults, groupUpdates: false });
    expect(toggle('groupUpdates').checked).toBe(false);
    expect(toggle('budgetAlerts').disabled).toBe(true);

    req.flush({ ...defaults, groupUpdates: false });
    await settle();
    expect(toggle('budgetAlerts').disabled).toBe(false);
    expect(success).toHaveBeenCalledWith('Grup hareketleri kapatıldı');
  });

  it('kapalı düğme açılınca "açıldı" der', async () => {
    await load();
    const success = vi.spyOn(toast, 'success');
    toggle('billReminders').click();
    await settle();
    http.expectOne(URL).flush({ ...defaults, billReminders: true });
    await settle();
    expect(success).toHaveBeenCalledWith('Fatura hatırlatmaları açıldı');
  });

  it('kayıt başarısız olursa düğme eski konumuna döner', async () => {
    await load();
    toggle('emailEnabled').click();
    await settle();
    expect(toggle('emailEnabled').checked).toBe(false);

    http.expectOne(URL).flush(null, { status: 503, statusText: 'Service Unavailable' });
    await settle();
    expect(toggle('emailEnabled').checked).toBe(true);
    expect(toggle('emailEnabled').disabled).toBe(false);
  });

  it('yüklenemezse hata ve tekrar dene', async () => {
    await settle();
    http.expectOne(URL).flush(null, { status: 500, statusText: 'Error' });
    await settle();
    expect(el().textContent).toContain('Bildirim tercihleri yüklenemedi');

    el().querySelector<HTMLButtonElement>('.alert button')!.click();
    await load();
    expect(el().querySelectorAll('input[role=switch]').length).toBe(6);
  });
});
