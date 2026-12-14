import { badgeText, notificationLink, relativeTime } from './notification.models';

describe('notificationLink', () => {
  it('refType/refId ye göre ilgili sayfayı döner', () => {
    expect(notificationLink({ refType: 'GROUP', refId: 7 })).toBe('/groups/7');
    expect(notificationLink({ refType: 'GROUP_INVITATION', refId: 3 })).toBe('/groups');
    expect(notificationLink({ refType: 'BUDGET', refId: 1 })).toBe('/budgets');
    expect(notificationLink({ refType: 'SUBSCRIPTION', refId: 1 })).toBe('/subscriptions');
    expect(notificationLink({ refType: 'BILL', refId: 1 })).toBe('/bills');
  });

  it('referans yoksa ya da bilinmiyorsa null döner', () => {
    expect(notificationLink({ refType: null, refId: null })).toBeNull();
    expect(notificationLink({ refType: 'BILINMEYEN', refId: 1 })).toBeNull();
  });
});

describe('relativeTime', () => {
  const now = new Date('2026-12-14T12:00:00Z');
  const ago = (ms: number) => new Date(now.getTime() - ms).toISOString();

  it('kısa süreleri Türkçe göreli yazar', () => {
    expect(relativeTime(ago(20_000), now)).toBe('az önce');
    expect(relativeTime(ago(5 * 60_000), now)).toBe('5 dk önce');
    expect(relativeTime(ago(3 * 3_600_000), now)).toBe('3 sa önce');
    expect(relativeTime(ago(30 * 3_600_000), now)).toBe('dün');
    expect(relativeTime(ago(4 * 86_400_000), now)).toBe('4 gün önce');
  });

  it('bir haftadan eskiyse tarih yazar', () => {
    expect(relativeTime('2026-11-02T10:00:00Z', now)).toBe('2 Kas 2026');
  });
});

describe('badgeText', () => {
  it('99 dan büyükse 99+ yazar', () => {
    expect(badgeText(7)).toBe('7');
    expect(badgeText(99)).toBe('99');
    expect(badgeText(150)).toBe('99+');
  });
});
