package com.cuzdan.budget.service;

import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.common.exception.BaseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * İşlem listesinde sıralama (plan §15: beyaz liste). İstemcinin gönderdiği alan adı doğrudan sorguya
 * gitmez: listede yoksa 400 döner. Böylece hatalı alan adı 500'e, iç alanlara göre sıralama
 * (ör. userId) bilgi sızıntısına dönüşmez.
 */
final class TransactionSorts {

    static final Set<String> ALLOWED = Set.of("transactionDate", "amount", "createdAt");
    static final Sort DEFAULT = Sort.by(Sort.Order.desc("transactionDate"));
    /** Eşit değerli kayıtlar (aynı tarih) sayfalar arasında yer değiştirmesin diye son sıralama anahtarı. */
    private static final Sort.Order TIE_BREAKER = Sort.Order.desc("id");

    private TransactionSorts() {
    }

    static Pageable sanitize(Pageable pageable) {
        Sort requested = pageable.getSort().isSorted() ? pageable.getSort() : DEFAULT;
        List<Sort.Order> orders = new ArrayList<>();
        for (Sort.Order order : requested) {
            if (!ALLOWED.contains(order.getProperty())) {
                throw new BaseException(BudgetErrorCode.INVALID_SORT_FIELD, order.getProperty(),
                        String.join(", ", ALLOWED.stream().sorted().toList()));
            }
            orders.add(new Sort.Order(order.getDirection(), order.getProperty()));
        }
        orders.add(TIE_BREAKER);
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(orders));
    }
}
