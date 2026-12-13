import { daysUntil } from '../../shared/date/days';
import { Bill, BadgeTone, dueBadge } from '../bills/bill.models';
import { BudgetStatus } from '../budgets/budget.models';
import { Subscription } from '../subscriptions/subscription.models';
import { CategorySummary, Transaction } from '../transactions/transaction.models';

/** GET /api/dashboard/summary?period=2026-12 (budget-service DashboardSummaryResponse, 4.2). */
export interface DashboardSummary {
  period: string;
  totalIncome: number;
  totalExpense: number;
  net: number;
  /** Ayın toplam bütçesinin kullanım yüzdesi; toplam bütçe tanımlı değilse null. */
  budgetUsagePercent: number | null;
  /** Önce toplam bütçe (category null), sonra kategori adına göre. */
  budgets: BudgetStatus[];
  /** Önümüzdeki 7 günde yenilenecek aktif abonelikler (seçilen aydan bağımsız, bugüne göre). */
  upcomingSubscriptions: Subscription[];
  /** Gecikmiş ve 7 gün içinde son günü olan ödenmemiş faturalar. */
  upcomingBills: Bill[];
  /** Son 5 işlem (aydan bağımsız); boşsa kullanıcı henüz hiç kayıt girmemiştir. */
  recentTransactions: Transaction[];
  /**
   * group-service'ten (Feign, 5.13) tüm gruplarımdaki toplam borç/alacak. group-service yanıt vermezse null
   * (fail-open): dashboard'ın geri kalanı yine gösterilir.
   */
  groupSummary: GroupBalanceSummary | null;
}

/** Gruplar arası toplanır, birbirinden düşülmez: bir grupta 50 borç, diğerinde 50 alacak → ikisi de 50. */
export interface GroupBalanceSummary {
  /** Borçlu olduğum grupların toplamı (pozitif). */
  totalOwed: number;
  /** Alacaklı olduğum grupların toplamı (pozitif). */
  totalReceivable: number;
  groupCount: number;
}

/** "Yaklaşan ödemeler" listesinin tek satırı: abonelik ya da fatura. */
export interface UpcomingPayment {
  kind: 'subscription' | 'bill';
  id: number;
  name: string;
  amount: number;
  date: string;
  category: CategorySummary;
  label: string;
  tone: BadgeTone;
  link: string;
}

/** Abonelik yenileme rozeti: bugün kırmızı değil sarı (borç değil, yalnızca çekim günü). */
function renewalBadge(date: string, today: Date): { label: string; tone: BadgeTone } {
  const days = daysUntil(date, today);
  if (days <= 0) {
    return { label: 'Bugün yenilenir', tone: 'warning' };
  }
  return { label: days === 1 ? 'Yarın yenilenir' : `${days} gün sonra`, tone: days <= 3 ? 'warning' : 'success' };
}

/**
 * Abonelik ve faturaları tek listede birleştirir; en yakın tarih önce, aynı günde fatura önce (gecikmesi borçtur).
 */
export function upcomingPayments(subscriptions: Subscription[], bills: Bill[], today: Date): UpcomingPayment[] {
  const rows: UpcomingPayment[] = [
    ...bills.map((b) => ({
      kind: 'bill' as const,
      id: b.id,
      name: b.name,
      amount: b.amount,
      date: b.dueDate,
      category: b.category,
      ...dueBadge(b.dueDate, today),
      link: '/bills',
    })),
    ...subscriptions.map((s) => ({
      kind: 'subscription' as const,
      id: s.id,
      name: s.name,
      amount: s.amount,
      date: s.nextBillingDate,
      category: s.category,
      ...renewalBadge(s.nextBillingDate, today),
      link: '/subscriptions',
    })),
  ];
  return rows.sort((a, b) => a.date.localeCompare(b.date) || (a.kind === b.kind ? 0 : a.kind === 'bill' ? -1 : 1));
}
