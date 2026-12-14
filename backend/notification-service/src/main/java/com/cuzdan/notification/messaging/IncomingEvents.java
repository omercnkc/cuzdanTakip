package com.cuzdan.notification.messaging;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * notification.queue'ya gelen olayların bu servisteki kopyaları (servisler birbirinin sınıfını paylaşmaz, sözleşme
 * JSON'dur). Yalnızca bildirim metni ve alıcı için gereken alanlar var; fazlası okunurken yok sayılır.
 * Olay tipi sabitleri {@code type} başlığıyla eşleşir (plan §5.2).
 */
public final class IncomingEvents {

    public static final String USER_REGISTERED = "user.registered";
    public static final String USER_DEACTIVATED = "user.deactivated";
    public static final String ANNOUNCEMENT_CREATED = "admin.announcement.created";
    public static final String MEMBER_INVITED = "group.member.invited";
    public static final String MEMBER_JOINED = "group.member.joined";
    public static final String MEMBER_LEFT = "group.member.left";
    public static final String EXPENSE_CREATED = "group.expense.created";
    public static final String EXPENSE_UPDATED = "group.expense.updated";
    public static final String EXPENSE_DELETED = "group.expense.deleted";
    public static final String SETTLEMENT_CREATED = "group.settlement.created";
    public static final String SETTLEMENT_CONFIRMED = "group.settlement.confirmed";
    public static final String SETTLEMENT_REJECTED = "group.settlement.rejected";
    public static final String DEBT_REMINDER = "group.debt.reminder";
    public static final String BUDGET_THRESHOLD = "budget.threshold.exceeded";
    public static final String SUBSCRIPTION_CHARGED = "subscription.charged";
    public static final String SUBSCRIPTION_REMINDER = "subscription.reminder";
    public static final String BILL_DUE = "bill.due.reminder";
    public static final String BILL_OVERDUE = "bill.overdue";
    public static final String MONTHLY_SUMMARY = "monthly.summary.ready";

    private IncomingEvents() {
    }

    // ---------- auth-service ----------

    public record UserRegistered(Long userId, String firstName) {
    }

    public record UserDeactivated(Long userId) {
    }

    /** A4: alıcı listesi olayda yok, S5 ile auth-service'ten alınır. */
    public record AnnouncementCreated(Long announcementId, String title, String message) {
    }

    // ---------- group-service ----------

    /** @param inviteeUserId kayıtlı değilse null: uygulama içi bildirim yok, davet e-postası inviteeEmail'e gider */
    public record MemberInvited(Long invitationId, Long groupId, String groupName, String inviteeEmail,
                                Long inviteeUserId) {
    }

    /** @param memberIds katılan hariç aktif üyeler */
    public record MemberJoined(Long groupId, String groupName, Long userId, String displayName, List<Long> memberIds) {
    }

    /** @param reason LEFT | REMOVED; @param memberIds ayrılan hariç kalan aktif üyeler */
    public record MemberLeft(Long groupId, String groupName, Long userId, String displayName, String reason,
                             List<Long> memberIds) {

        public boolean removed() {
            return "REMOVED".equals(reason);
        }
    }

    public record ExpenseShare(Long userId, BigDecimal amount) {
    }

    /** created ve updated aynı alanlarla gelir (updated'ta fazladan version var, burada gerekmez). */
    public record ExpenseChanged(Long expenseId, Long groupId, String groupName, Long actorId, String actorName,
                                 Long paidByUserId, BigDecimal amount, String currency, String description,
                                 List<ExpenseShare> shares) {
    }

    public record ExpenseDeleted(Long expenseId, Long groupId, String groupName, Long actorId, String actorName,
                                 String description, BigDecimal amount, List<Long> participantIds) {
    }

    /** Borçlu (from) alacaklıya (to) ödediğini bildirdi; alacaklı onaylar. */
    public record SettlementCreated(Long settlementId, Long groupId, String groupName, Long fromUserId, String fromName,
                                    Long toUserId, BigDecimal amount) {
    }

    public record SettlementResponded(Long settlementId, Long groupId, String groupName, Long fromUserId,
                                      String toName, BigDecimal amount, boolean confirmed) {
    }

    public record GroupDebt(Long groupId, String groupName, BigDecimal amount, String currency) {
    }

    public record DebtReminder(Long userId, List<GroupDebt> groups) {
    }

    // ---------- budget-service ----------

    /** @param alertLevel 80 (uyarı) | 100 (aşıldı) */
    public record BudgetThreshold(Long userId, Long budgetId, String categoryName, YearMonth period,
                                  BigDecimal limitAmount, BigDecimal spentAmount, BigDecimal percent, int alertLevel) {
    }

    public record SubscriptionCharged(Long userId, Long subscriptionId, String name, BigDecimal amount,
                                      String currency, LocalDate nextBillingDate) {
    }

    public record SubscriptionReminder(Long userId, Long subscriptionId, String name, BigDecimal amount,
                                       String currency, LocalDate billingDate, int daysLeft) {
    }

    public record BillDue(Long userId, Long billId, String name, BigDecimal amount, LocalDate dueDate, int daysLeft) {
    }

    public record BillOverdue(Long userId, Long billId, String name, BigDecimal amount, LocalDate dueDate) {
    }

    public record MonthlySummary(Long userId, YearMonth period, BigDecimal totalIncome, BigDecimal totalExpense,
                                 BigDecimal net, int transactionCount) {
    }
}
