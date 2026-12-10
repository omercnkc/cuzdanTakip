package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.PaymentMethod;
import com.cuzdan.budget.entity.Transaction;
import com.cuzdan.budget.entity.TransactionSource;
import com.cuzdan.budget.entity.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import org.springframework.data.jpa.domain.Specification;

/**
 * İşlem listesi filtreleri (plan §15). Her metot tek bir WHERE koşulu üretir; servis yalnızca
 * dolu filtreleri {@code Specification.allOf} ile birleştirir. Soft delete koşulu burada yok:
 * Transaction üzerindeki @SQLRestriction her sorguya kendisi ekler.
 */
public final class TransactionSpecifications {

    /** LIKE kaçış karakteri; kullanıcının yazdığı % ve _ joker değil düz metin olarak aranır. */
    private static final char LIKE_ESCAPE = '\\';

    private TransactionSpecifications() {
    }

    /** Sahiplik: her sorguda zorunlu. */
    public static Specification<Transaction> ownedBy(Long userId) {
        return (root, query, cb) -> cb.equal(root.get("userId"), userId);
    }

    public static Specification<Transaction> hasType(TransactionType type) {
        return (root, query, cb) -> cb.equal(root.get("type"), type);
    }

    /** category_id üzerinden; kategoriler tablosuna join gerekmez. */
    public static Specification<Transaction> categoryIn(Collection<Long> categoryIds) {
        return (root, query, cb) -> root.get("category").get("id").in(categoryIds);
    }

    /** Başlangıç dahil. */
    public static Specification<Transaction> dateFrom(LocalDate startDate) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("transactionDate"), startDate);
    }

    /** Bitiş dahil. */
    public static Specification<Transaction> dateTo(LocalDate endDate) {
        return (root, query, cb) -> cb.lessThanOrEqualTo(root.get("transactionDate"), endDate);
    }

    public static Specification<Transaction> amountMin(BigDecimal minAmount) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("amount"), minAmount);
    }

    public static Specification<Transaction> amountMax(BigDecimal maxAmount) {
        return (root, query, cb) -> cb.lessThanOrEqualTo(root.get("amount"), maxAmount);
    }

    public static Specification<Transaction> hasPaymentMethod(PaymentMethod paymentMethod) {
        return (root, query, cb) -> cb.equal(root.get("paymentMethod"), paymentMethod);
    }

    public static Specification<Transaction> hasSource(TransactionSource source) {
        return (root, query, cb) -> cb.equal(root.get("source"), source);
    }

    /**
     * Açıklamada geçen metin. Büyük/küçük harf duyarsızlığı kolonun collation'ından gelir
     * (utf8mb4_turkish_ci: "ŞEKER" ile "şeker" eşleşir); lower() kullanılmaz.
     */
    public static Specification<Transaction> descriptionContains(String text) {
        String pattern = "%" + escapeLike(text.trim()) + "%";
        return (root, query, cb) -> cb.like(root.get("description"), pattern, LIKE_ESCAPE);
    }

    static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
