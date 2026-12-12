package com.cuzdan.group.repository;

import com.cuzdan.group.entity.ExpenseCategory;
import com.cuzdan.group.entity.ExpenseShare;
import com.cuzdan.group.entity.GroupExpense;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.data.jpa.domain.Specification;

/**
 * Grup harcaması listesinin filtreleri (plan §8.3, §15: "Specification + Pageable"). Her metot tek bir WHERE
 * koşulu üretir; servis yalnızca dolu filtreleri {@code Specification.allOf} ile birleştirir.
 */
public final class GroupExpenseSpecifications {

    private static final char LIKE_ESCAPE = '\\';

    private GroupExpenseSpecifications() {
    }

    /** Zorunlu: bu grubun silinmemiş harcamaları. GroupExpense'te @SQLRestriction yok, koşul burada açıkça yazılır. */
    public static Specification<GroupExpense> activeInGroup(Long groupId) {
        return (root, query, cb) -> cb.and(
                cb.equal(root.get("group").get("id"), groupId),
                cb.isNull(root.get("deletedAt")));
    }

    public static Specification<GroupExpense> paidBy(Long userId) {
        return (root, query, cb) -> cb.equal(root.get("paidByUserId"), userId);
    }

    /**
     * Kullanıcının payı olan harcamalar: {@code EXISTS (SELECT 1 FROM expense_shares ...)}. JOIN yerine alt sorgu:
     * JOIN satırları çoğaltabilir ve sayfalama / COUNT sorgusu için DISTINCT gerektirirdi; EXISTS her harcamayı
     * en fazla bir kez döndürür.
     */
    public static Specification<GroupExpense> hasParticipant(Long userId) {
        return (root, query, cb) -> {
            Subquery<Long> sub = query.subquery(Long.class);
            var share = sub.from(ExpenseShare.class);
            sub.select(share.get("id"))
                    .where(cb.equal(share.get("expense"), root), cb.equal(share.get("userId"), userId));
            return cb.exists(sub);
        };
    }

    public static Specification<GroupExpense> hasCategory(ExpenseCategory category) {
        return (root, query, cb) -> cb.equal(root.get("category"), category);
    }

    /** Başlangıç dahil. */
    public static Specification<GroupExpense> dateFrom(LocalDate startDate) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("expenseDate"), startDate);
    }

    /** Bitiş dahil. */
    public static Specification<GroupExpense> dateTo(LocalDate endDate) {
        return (root, query, cb) -> cb.lessThanOrEqualTo(root.get("expenseDate"), endDate);
    }

    public static Specification<GroupExpense> amountMin(BigDecimal minAmount) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("amount"), minAmount);
    }

    public static Specification<GroupExpense> amountMax(BigDecimal maxAmount) {
        return (root, query, cb) -> cb.lessThanOrEqualTo(root.get("amount"), maxAmount);
    }

    /**
     * Açıklamada geçen metin. Büyük/küçük harf duyarsızlığı kolonun collation'ından gelir (utf8mb4_turkish_ci);
     * kullanıcının yazdığı % ve _ joker değil düz metin olarak aranır.
     */
    public static Specification<GroupExpense> descriptionContains(String text) {
        String pattern = "%" + escapeLike(text.trim()) + "%";
        return (root, query, cb) -> cb.like(root.get("description"), pattern, LIKE_ESCAPE);
    }

    static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
