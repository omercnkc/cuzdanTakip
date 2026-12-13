/** group-service grup ve davet DTO'larının karşılıkları (GroupResponse, InvitationResponse, istekler). */

export type GroupStatus = 'ACTIVE' | 'ARCHIVED';
export type MemberRole = 'OWNER' | 'MEMBER';
export type InvitationStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'CANCELLED' | 'EXPIRED';

export interface Group {
  id: number;
  name: string;
  description: string | null;
  status: GroupStatus;
  currency: string;
  ownerId: number;
  myRole: MemberRole;
  memberCount: number;
  /** Pozitif: gruptan alacaklıyım; negatif: borçluyum; 0: ödeşik. */
  myBalance: number;
  /** Yalnızca OWNER'a dolu gelir. */
  inviteCode: string | null;
  createdAt: string;
}

export interface GroupRequest {
  name: string;
  description: string | null;
}

export interface Invitation {
  id: number;
  groupId: number;
  groupName: string;
  inviterName: string;
  inviteeEmail: string;
  registered: boolean;
  status: InvitationStatus;
  expiresAt: string;
  createdAt: string;
}

/** Bakiyenin anlamı: renk (gelir yeşili / gider kırmızısı) ve metin buradan gelir. */
export type BalanceTone = 'receivable' | 'owed' | 'settled';

/** Kuruş altı farklar (ör. 0.001) ödeşik sayılır; backend tutarları 2 ondalıkla gönderir. */
export function balanceTone(balance: number): BalanceTone {
  if (balance >= 0.005) {
    return 'receivable';
  }
  return balance <= -0.005 ? 'owed' : 'settled';
}

export const BALANCE_LABELS: Record<BalanceTone, string> = {
  receivable: 'Alacaklısın',
  owed: 'Borçlusun',
  settled: 'Ödeşiksin',
};

export const BALANCE_CLASSES: Record<BalanceTone, string> = {
  receivable: 'text-income',
  owed: 'text-expense',
  settled: 'text-body-secondary',
};

/** Davet kodu alfabesi (group-service InviteCodeGenerator): karışan I, O, 0, 1 yok; 8 karakter. */
export const INVITE_CODE_PATTERN = /^[A-HJ-NP-Z2-9]{8}$/;

/** Kullanıcının yazdığı kodu sunucunun beklediği biçime getirir: boşluk ve tireler atılır, büyük harf. */
export function normalizeInviteCode(value: string): string {
  return value.replace(/[\s-]/g, '').toUpperCase();
}

// ---------- üyeler ve harcamalar (5.16) ----------

export interface Member {
  userId: number;
  displayName: string;
  email: string;
  role: MemberRole;
  joinedAt: string;
  /** Pozitif: gruptan alacaklı; negatif: borçlu. */
  balance: number;
}

export type SplitType = 'EQUAL' | 'EXACT' | 'PERCENTAGE';
export const SPLIT_TYPES: readonly SplitType[] = ['EQUAL', 'EXACT', 'PERCENTAGE'];
export const SPLIT_LABELS: Record<SplitType, string> = { EQUAL: 'Eşit', EXACT: 'Tutar', PERCENTAGE: 'Yüzde' };

export type ExpenseCategory = 'FOOD' | 'RENT' | 'TRAVEL' | 'BILLS' | 'SHOPPING' | 'OTHER';
export const EXPENSE_CATEGORIES: readonly ExpenseCategory[] = ['FOOD', 'RENT', 'TRAVEL', 'BILLS', 'SHOPPING', 'OTHER'];

/** Ad ve renk group-service ExpenseCategory enum'ıyla aynı (grafiklerle tutarlı); ikonlar yalnızca arayüzde. */
export const CATEGORY_INFO: Record<ExpenseCategory, { name: string; color: string; icon: string }> = {
  FOOD: { name: 'Yemek', color: '#22c55e', icon: 'bi-cup-hot' },
  RENT: { name: 'Kira', color: '#6366f1', icon: 'bi-house' },
  TRAVEL: { name: 'Seyahat', color: '#0ea5e9', icon: 'bi-airplane' },
  BILLS: { name: 'Faturalar', color: '#f59e0b', icon: 'bi-receipt' },
  SHOPPING: { name: 'Alışveriş', color: '#ec4899', icon: 'bi-bag' },
  OTHER: { name: 'Diğer', color: '#94a3b8', icon: 'bi-three-dots' },
};

/** Liste satırı (GroupExpenseSummaryResponse). */
export interface GroupExpenseSummary {
  id: number;
  description: string;
  amount: number;
  currency: string;
  category: ExpenseCategory;
  expenseDate: string;
  splitType: SplitType;
  paidByUserId: number;
  paidByName: string;
  participantCount: number;
  /** İsteği yapanın payı; harcamaya katılmıyorsa null. */
  myShare: number | null;
  /** Ekleyen ya da OWNER ve grup aktif: düzenle/sil gösterilir (asıl kontrol sunucuda). */
  editable: boolean;
  createdAt: string;
}

export interface ExpenseShare {
  userId: number;
  displayName: string;
  amount: number;
  /** Yalnızca PERCENTAGE'de dolu. */
  percent: number | null;
}

/** Detay (GroupExpenseResponse): paylarla birlikte. */
export interface GroupExpense extends Omit<GroupExpenseSummary, 'participantCount' | 'myShare'> {
  createdBy: number;
  createdByName: string;
  updatedAt: string;
  shares: ExpenseShare[];
}

/** POST/PUT gövdesi. Tutarlar string: BigDecimal hassasiyeti korunur, float'a çevrilmez. */
export interface GroupExpenseRequest {
  description: string;
  amount: string;
  paidByUserId: number;
  category: ExpenseCategory;
  expenseDate: string;
  splitType: SplitType;
  participantIds: number[] | null;
  shares: { userId: number; amount: string | null; percent: string | null }[] | null;
}

// ---------- bakiyeler ve ödemeler (5.17) ----------

/** GET /balances satırı: pozitif alacaklı, negatif borçlu; toplam her zaman 0. */
export interface MemberBalance {
  userId: number;
  displayName: string;
  balance: number;
  /** false: gruptan ayrılmış ama bakiyesi hesapta duruyor. */
  active: boolean;
}

/** GET /balances/simplified: borç sadeleştirme sonucu "from, to'ya amount ödemeli". */
export interface Transfer {
  fromUserId: number;
  fromName: string;
  toUserId: number;
  toName: string;
  amount: number;
}

export type SettlementStatus = 'PENDING' | 'CONFIRMED' | 'REJECTED';
export const SETTLEMENT_STATUSES: readonly SettlementStatus[] = ['PENDING', 'CONFIRMED', 'REJECTED'];
export const SETTLEMENT_STATUS_INFO: Record<SettlementStatus, { label: string; badge: string; icon: string }> = {
  PENDING: { label: 'Onay bekliyor', badge: 'text-bg-warning', icon: 'bi-hourglass-split' },
  CONFIRMED: { label: 'Onaylandı', badge: 'text-bg-success', icon: 'bi-check-circle' },
  REJECTED: { label: 'Reddedildi', badge: 'text-bg-danger', icon: 'bi-x-circle' },
};

export interface Settlement {
  id: number;
  fromUserId: number;
  fromName: string;
  toUserId: number;
  toName: string;
  amount: number;
  note: string | null;
  status: SettlementStatus;
  createdAt: string;
  confirmedAt: string | null;
  /** İsteği yapan alacaklı ve ödeme bekliyor: Onayla/Reddet gösterilir. */
  canRespond: boolean;
}

export interface SettlementRequest {
  toUserId: number;
  amount: string;
  note: string | null;
}
