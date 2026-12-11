package com.cuzdan.budget.service;

import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** İşlem listesinde sıralama: tarih, tutar, oluşturulma; varsayılan en yeni işlem önce. */
final class TransactionSorts {

    static final Set<String> ALLOWED = Set.of("transactionDate", "amount", "createdAt");
    static final Sort DEFAULT = Sort.by(Sort.Order.desc("transactionDate"));

    private static final SortWhitelist WHITELIST = new SortWhitelist(ALLOWED, DEFAULT, Sort.Order.desc("id"));

    private TransactionSorts() {
    }

    static Pageable sanitize(Pageable pageable) {
        return WHITELIST.sanitize(pageable);
    }
}
