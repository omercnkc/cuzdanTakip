import { CategorySummary } from '../transactions/transaction.models';

/** budget-service bütçe DTO'larının karşılıkları (BudgetResponse, BudgetStatusResponse, istekler, kopyalama). */

/** NORMAL: eşik altı · WARNING: eşik ile limit arası · EXCEEDED: limit aşıldı (backend hesaplar). */
export type BudgetLevel = 'NORMAL' | 'WARNING' | 'EXCEEDED';

export const DEFAULT_ALERT_THRESHOLD = 80;

export interface Budget {
  id: number;
  /** null: o ayın toplam bütçesi (tüm giderler). */
  category: CategorySummary | null;
  period: string;
  limitAmount: number;
  alertThreshold: number;
}

export interface BudgetStatus extends Budget {
  /** O ayın giderleri; abonelik, fatura ve grup kaynaklılar dahil. */
  spent: number;
  /** limit − harcanan; aşıldıysa negatif. */
  remaining: number;
  /** Bir ondalık; aşımda 100'den büyük. */
  percent: number;
  level: BudgetLevel;
}

export interface BudgetCreateRequest {
  categoryId: number | null;
  period: string;
  limitAmount: string;
  alertThreshold: number;
}

export interface BudgetUpdateRequest {
  limitAmount: string;
  alertThreshold: number;
}

export interface BudgetCopyResponse {
  copied: number;
  /** Hedefte zaten olan ya da kategorisi pasifleşmiş olanlar. */
  skipped: number;
  budgets: Budget[];
}

/** İlerleme çubuğu rengi (plan §14.2 #7): yeşil eşik altı, sarı eşik–%100, kırmızı aşım. */
export const LEVEL_TONES: Record<BudgetLevel, 'success' | 'warning' | 'danger'> = {
  NORMAL: 'success',
  WARNING: 'warning',
  EXCEEDED: 'danger',
};

/** Çubuk genişliği yüzdesi: 0–100 arasına kırpılır (aşımda çubuk dolu ve kırmızı). */
export function barWidth(percent: number): number {
  return Math.min(Math.max(percent, 0), 100);
}
