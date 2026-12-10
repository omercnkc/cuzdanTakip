package com.cuzdan.budget.repository;

import com.cuzdan.budget.dto.response.TransactionTotals;
import com.cuzdan.budget.entity.Transaction;
import org.springframework.data.jpa.domain.Specification;

/** Spring Data özel sorgu parçası; uygulaması TransactionTotalsRepositoryImpl (adı bu kurala bağlı). */
public interface TransactionTotalsRepository {

    /** Liste sorgusuyla aynı Specification'ı kullanır: toplam ile listedeki kayıtlar her zaman tutarlıdır. */
    TransactionTotals sumTotals(Specification<Transaction> spec);
}
