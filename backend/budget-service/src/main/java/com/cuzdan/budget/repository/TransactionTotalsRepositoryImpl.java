package com.cuzdan.budget.repository;

import com.cuzdan.budget.dto.response.TransactionTotals;
import com.cuzdan.budget.entity.Transaction;
import com.cuzdan.budget.entity.TransactionType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Root;
import java.math.BigDecimal;
import org.springframework.data.jpa.domain.Specification;

/**
 * Tek SQL:
 * {@code SELECT SUM(CASE WHEN type='INCOME' THEN amount ELSE 0 END), SUM(CASE WHEN type='EXPENSE' ...), COUNT(*)}.
 * Criteria sorgusu da @SQLRestriction'a tabidir; silinmiş kayıtlar toplama girmez.
 */
class TransactionTotalsRepositoryImpl implements TransactionTotalsRepository {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public TransactionTotals sumTotals(Specification<Transaction> spec) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<Transaction> root = query.from(Transaction.class);

        query.select(cb.tuple(
                        cb.sum(amountOf(cb, root, TransactionType.INCOME)).alias("income"),
                        cb.sum(amountOf(cb, root, TransactionType.EXPENSE)).alias("expense"),
                        cb.count(root).alias("count")))
                .where(spec.toPredicate(root, query, cb));

        Tuple result = entityManager.createQuery(query).getSingleResult();
        // Eşleşen kayıt yoksa SUM null döner; TransactionTotals.of sıfıra çevirir
        return TransactionTotals.of(result.get("income", BigDecimal.class), result.get("expense", BigDecimal.class),
                result.get("count", Long.class));
    }

    private static Expression<BigDecimal> amountOf(CriteriaBuilder cb, Root<Transaction> root, TransactionType type) {
        return cb.<BigDecimal>selectCase()
                .when(cb.equal(root.get("type"), type), root.<BigDecimal>get("amount"))
                .otherwise(BigDecimal.ZERO);
    }
}
