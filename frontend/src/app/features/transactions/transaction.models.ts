import { PageResponse } from '../../shared/models/page-response.model';

/** budget-service DTO'larının karşılıkları (TransactionResponse, TransactionTotals, CategoryResponse). */

export type TransactionType = 'INCOME' | 'EXPENSE';
export type PaymentMethod = 'CASH' | 'CARD' | 'TRANSFER';
export type TransactionSource = 'MANUAL' | 'BILL' | 'SUBSCRIPTION' | 'GROUP';

export const PAYMENT_METHODS: readonly PaymentMethod[] = ['CASH', 'CARD', 'TRANSFER'];
export const TRANSACTION_SOURCES: readonly TransactionSource[] = ['MANUAL', 'SUBSCRIPTION', 'BILL', 'GROUP'];

export const PAYMENT_METHOD_LABELS: Record<PaymentMethod, string> = {
  CASH: 'Nakit',
  CARD: 'Kart',
  TRANSFER: 'Havale/EFT',
};

export const SOURCE_LABELS: Record<TransactionSource, string> = {
  MANUAL: 'Manuel',
  SUBSCRIPTION: 'Abonelik',
  BILL: 'Fatura',
  GROUP: 'Grup harcaması',
};

export const SOURCE_ICONS: Record<TransactionSource, string> = {
  MANUAL: 'bi-pencil',
  SUBSCRIPTION: 'bi-arrow-repeat',
  BILL: 'bi-receipt',
  GROUP: 'bi-people',
};

export interface CategorySummary {
  id: number;
  name: string;
  icon: string;
  color: string;
}

export interface Transaction {
  id: number;
  type: TransactionType;
  category: CategorySummary;
  /** JSON'da sayı; hesaplama yapılmaz, yalnızca gösterilir (MoneyPipe). */
  amount: number;
  currency: string;
  transactionDate: string;
  description: string | null;
  paymentMethod: PaymentMethod | null;
  source: TransactionSource;
  sourceRefId: number | null;
  /** false: abonelik/grup gibi otomatik kayıt; düzenle/sil gizlenir, kaynak rozeti gösterilir. */
  editable: boolean;
}

/** POST/PUT gövdesi. amount string: float'a çevrilmeden backend BigDecimal'ına gider. */
export interface TransactionRequest {
  type: TransactionType;
  categoryId: number;
  amount: string;
  transactionDate: string;
  description: string | null;
  paymentMethod: PaymentMethod | null;
}

export interface TransactionTotals {
  income: number;
  expense: number;
  net: number;
  count: number;
}

export interface TransactionListResponse {
  page: PageResponse<Transaction>;
  /** Filtreye uyan TÜM kayıtların toplamı (yalnızca bu sayfanınki değil). */
  totals: TransactionTotals;
}

export interface Category {
  id: number;
  name: string;
  type: TransactionType;
  icon: string;
  color: string;
  system: boolean;
  /** false: silinmiş ama geçmiş işlemlerde kullanılan kategori; yeni kayıtta seçilemez. */
  active: boolean;
}

/** Ekran metinleri tipe göre: aynı bileşen hem gelir hem gider ekranıdır. */
export interface TypeTexts {
  title: string;
  singular: string;
  emptyTitle: string;
  emptyDescription: string;
  icon: string;
}

export const TYPE_TEXTS: Record<TransactionType, TypeTexts> = {
  INCOME: {
    title: 'Gelirler',
    singular: 'Gelir',
    emptyTitle: 'Henüz gelir yok',
    emptyDescription: 'Maaş, ek gelir gibi kazançlarını ekleyerek başla',
    icon: 'bi-arrow-down-circle',
  },
  EXPENSE: {
    title: 'Giderler',
    singular: 'Gider',
    emptyTitle: 'Henüz gider yok',
    emptyDescription: 'Harcamalarını ekleyerek nereye para gittiğini gör',
    icon: 'bi-arrow-up-circle',
  },
};
