/** notification-service NotificationType (plan §7.4). */
export type NotificationType =
  | 'BUDGET_ALERT'
  | 'SUBSCRIPTION'
  | 'BILL'
  | 'GROUP_EXPENSE'
  | 'GROUP_INVITE'
  | 'GROUP_MEMBER'
  | 'SETTLEMENT'
  | 'DEBT_REMINDER'
  | 'MONTHLY_SUMMARY'
  | 'SYSTEM';

export const NOTIFICATION_TYPES: readonly NotificationType[] = [
  'BUDGET_ALERT', 'SUBSCRIPTION', 'BILL', 'GROUP_EXPENSE', 'GROUP_INVITE',
  'GROUP_MEMBER', 'SETTLEMENT', 'DEBT_REMINDER', 'MONTHLY_SUMMARY', 'SYSTEM',
];

export interface AppNotification {
  id: number;
  type: NotificationType;
  title: string;
  message: string;
  /** GROUP, GROUP_INVITATION, BUDGET, SUBSCRIPTION, BILL ya da null */
  refType: string | null;
  refId: number | null;
  isRead: boolean;
  readAt: string | null;
  createdAt: string;
}

export interface UnreadCountResponse {
  count: number;
}

export interface ReadAllResponse {
  updated: number;
}

/** Tür başına ikon ve etiket (zil menüsü, bildirimler sayfası filtresi). */
export const NOTIFICATION_TYPE_META: Record<NotificationType, { label: string; icon: string; tone: string }> = {
  BUDGET_ALERT: { label: 'Bütçe uyarısı', icon: 'bi-exclamation-triangle', tone: 'warning' },
  SUBSCRIPTION: { label: 'Abonelik', icon: 'bi-arrow-repeat', tone: 'primary' },
  BILL: { label: 'Fatura', icon: 'bi-receipt', tone: 'primary' },
  GROUP_EXPENSE: { label: 'Grup harcaması', icon: 'bi-cart', tone: 'success' },
  GROUP_INVITE: { label: 'Grup daveti', icon: 'bi-envelope-paper', tone: 'info' },
  GROUP_MEMBER: { label: 'Grup üyeliği', icon: 'bi-people', tone: 'info' },
  SETTLEMENT: { label: 'Ödeşme', icon: 'bi-cash-coin', tone: 'success' },
  DEBT_REMINDER: { label: 'Borç hatırlatma', icon: 'bi-alarm', tone: 'danger' },
  MONTHLY_SUMMARY: { label: 'Aylık özet', icon: 'bi-calendar-check', tone: 'secondary' },
  SYSTEM: { label: 'Sistem', icon: 'bi-megaphone', tone: 'secondary' },
};

/**
 * Bildirime tıklanınca gidilecek sayfa (refType/refId). Davetler grup sayfasının üstünde listelenir; bütçe, abonelik ve
 * faturanın ayrı detay sayfası olmadığı için kendi liste ekranlarına gidilir. Referans yoksa null (tıklama yalnızca okundu yapar).
 */
export function notificationLink(n: Pick<AppNotification, 'refType' | 'refId'>): string | null {
  switch (n.refType) {
    case 'GROUP':
      return n.refId != null ? `/groups/${n.refId}` : '/groups';
    case 'GROUP_INVITATION':
      return '/groups';
    case 'BUDGET':
      return '/budgets';
    case 'SUBSCRIPTION':
      return '/subscriptions';
    case 'BILL':
      return '/bills';
    default:
      return null;
  }
}

const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;

/** "az önce", "5 dk önce", "3 sa önce", "dün", "4 gün önce"; bir haftadan eskiyse tarih (12 Ara 2026). */
export function relativeTime(iso: string, now: Date = new Date()): string {
  const date = new Date(iso);
  const diff = now.getTime() - date.getTime();
  if (diff < MINUTE) return 'az önce';
  if (diff < HOUR) return `${Math.floor(diff / MINUTE)} dk önce`;
  if (diff < DAY) return `${Math.floor(diff / HOUR)} sa önce`;
  const days = Math.floor(diff / DAY);
  if (days === 1) return 'dün';
  if (days < 7) return `${days} gün önce`;
  return date.toLocaleDateString('tr-TR', { day: 'numeric', month: 'short', year: 'numeric' });
}

/** Rozet metni: 99'dan fazlası "99+". */
export function badgeText(count: number): string {
  return count > 99 ? '99+' : String(count);
}
