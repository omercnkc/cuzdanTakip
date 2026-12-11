import { daysUntil } from '../../shared/date/days';
import { CategorySummary, PaymentMethod } from '../transactions/transaction.models';

/** budget-service fatura DTO'larının karşılıkları (BillResponse, BillRequest, BillPayRequest, BillPayResponse). */

export type BillStatus = 'PENDING' | 'OVERDUE' | 'PAID';
export type BillRecurrence = 'NONE' | 'MONTHLY';

export const BILL_STATUSES: readonly BillStatus[] = ['PENDING', 'OVERDUE', 'PAID'];
export const BILL_NAME_MAX = 100;

export interface Bill {
  id: number;
  name: string;
  category: CategorySummary;
  amount: number;
  /** Son ödeme tarihi; geçmiş ve ödenmemişse durum OVERDUE (gece job'u ya da oluşturma anında). */
  dueDate: string;
  /** MONTHLY faturada sonraki ayların son ödeme günü (ayda yoksa ayın son günü). */
  dueDay: number;
  status: BillStatus;
  recurrence: BillRecurrence;
  paidDate: string | null;
  /** Gerçekte ödenen; fatura tutarından farklı olabilir (indirim, gecikme faizi). */
  paidAmount: number | null;
  paidTransactionId: number | null;
}

export interface BillRequest {
  name: string;
  categoryId: number;
  amount: string;
  dueDate: string;
  recurrence: BillRecurrence;
}

/** Boş alanlar backend'de: tutar = fatura tutarı, tarih = bugün. */
export interface BillPayRequest {
  paidAmount: string | null;
  paidDate: string | null;
  paymentMethod: PaymentMethod | null;
}

export interface BillPayResponse {
  bill: Bill;
  transactionId: number;
  /** MONTHLY ise açılan sonraki ayın faturası. */
  nextBill: Bill | null;
}

export type BadgeTone = 'danger' | 'warning' | 'success';

/** Son ödeme gününe bu kadar gün (ve daha az) kaldıysa sarı: gece hatırlatması da 3 gün kala gider. */
export const DUE_SOON_DAYS = 3;

/**
 * Ödenmemiş faturanın kalan gün rozeti (plan §14.2 #5): geçmiş ya da bugün kırmızı, 1–3 gün sarı, sonrası yeşil.
 */
export function dueBadge(dueDate: string, today: Date): { label: string; tone: BadgeTone } {
  const days = daysUntil(dueDate, today);
  if (days < 0) {
    return { label: `${-days} gün gecikti`, tone: 'danger' };
  }
  if (days === 0) {
    return { label: 'Bugün son gün', tone: 'danger' };
  }
  if (days === 1) {
    return { label: 'Yarın son gün', tone: 'warning' };
  }
  return { label: `${days} gün kaldı`, tone: days <= DUE_SOON_DAYS ? 'warning' : 'success' };
}
