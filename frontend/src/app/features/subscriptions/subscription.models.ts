import { CategorySummary } from '../transactions/transaction.models';

/** budget-service abonelik DTO'larının karşılıkları (SubscriptionResponse, SubscriptionListResponse, SubscriptionRequest). */

export type BillingCycle = 'WEEKLY' | 'MONTHLY' | 'YEARLY';
export type SubscriptionStatus = 'ACTIVE' | 'PAUSED' | 'CANCELLED';

export const BILLING_CYCLES: readonly BillingCycle[] = ['WEEKLY', 'MONTHLY', 'YEARLY'];

export const CYCLE_LABELS: Record<BillingCycle, string> = { WEEKLY: 'Haftalık', MONTHLY: 'Aylık', YEARLY: 'Yıllık' };
/** Tutarın yanında: "229,99 ₺ / ay". */
export const CYCLE_UNITS: Record<BillingCycle, string> = { WEEKLY: 'hafta', MONTHLY: 'ay', YEARLY: 'yıl' };

export const STATUS_LABELS: Record<SubscriptionStatus, string> = {
  ACTIVE: 'Aktif',
  PAUSED: 'Durduruldu',
  CANCELLED: 'İptal edildi',
};

/** Backend SubscriptionRequest sınırları. */
export const SUBSCRIPTION_NAME_MAX = 100;
export const REMINDER_DAYS_MAX = 30;
export const DEFAULT_REMINDER_DAYS = 3;

export interface Subscription {
  id: number;
  name: string;
  category: CategorySummary;
  amount: number;
  currency: string;
  billingCycle: BillingCycle;
  startDate: string;
  nextBillingDate: string;
  endDate: string | null;
  reminderDaysBefore: number;
  /** false: ödeme günü gider kaydı oluşmaz, yalnızca hatırlatma yapılır. */
  autoCreateExpense: boolean;
  status: SubscriptionStatus;
  /** Aylığa normalize maliyet (yıllık / 12): haftalık 100 ₺ → 433,33 ₺. */
  monthlyCost: number;
}

export interface SubscriptionListResponse {
  items: Subscription[];
  activeCount: number;
  /** Yalnızca ACTIVE aboneliklerin toplamları; backend hesaplar (yuvarlama tek yerde). */
  monthlyTotal: number;
  yearlyTotal: number;
}

/** POST/PUT gövdesi. amount string: float'a çevrilmeden backend BigDecimal'ına gider. */
export interface SubscriptionRequest {
  name: string;
  categoryId: number;
  amount: string;
  billingCycle: BillingCycle;
  startDate: string;
  endDate: string | null;
  reminderDaysBefore: number;
  autoCreateExpense: boolean;
}

/** "2026-12-14" ile bugün arasındaki takvim günü farkı (saat ve yaz saati etkisiz). */
export function daysUntil(isoDate: string, today: Date): number {
  const [year, month, day] = isoDate.split('-').map(Number);
  const target = Date.UTC(year, month - 1, day);
  const base = Date.UTC(today.getFullYear(), today.getMonth(), today.getDate());
  return Math.round((target - base) / 86_400_000);
}

/** Kartta sonraki ödeme: "Bugün", "Yarın", "5 gün sonra"; geçmiş (job henüz işlemedi) "Bugün işlenecek". */
export function relativeDay(days: number): string {
  if (days <= 0) {
    return days === 0 ? 'Bugün' : 'İşleniyor';
  }
  return days === 1 ? 'Yarın' : `${days} gün sonra`;
}
