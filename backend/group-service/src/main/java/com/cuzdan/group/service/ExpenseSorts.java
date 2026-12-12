package com.cuzdan.group.service;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.group.exception.GroupErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Harcama listesinde sıralama beyaz listesi (plan §15, budget-service'teki SortWhitelist ile aynı kural).
 * İstemcinin gönderdiği alan adı doğrudan sorguya gitmez: listede yoksa 400. Böylece hatalı ad 500'e, iç alana göre
 * sıralama (ör. createdBy) bilgi sızıntısına dönüşmez. Eşit değerli kayıtlar sayfalar arasında yer değiştirmesin
 * diye en sona id eklenir (aynı gün 30 harcama varsa 1. ve 2. sayfa her istekte aynı kalır).
 */
final class ExpenseSorts {

    static final Set<String> ALLOWED = Set.of("expenseDate", "amount", "createdAt");
    static final Sort DEFAULT = Sort.by(Sort.Order.desc("expenseDate"), Sort.Order.desc("createdAt"));
    private static final Sort.Order TIE_BREAKER = Sort.Order.desc("id");

    private ExpenseSorts() {
    }

    static Pageable sanitize(Pageable pageable) {
        Sort requested = pageable.getSort().isSorted() ? pageable.getSort() : DEFAULT;
        List<Sort.Order> orders = new ArrayList<>();
        for (Sort.Order order : requested) {
            if (!ALLOWED.contains(order.getProperty())) {
                throw new BaseException(GroupErrorCode.INVALID_SORT_FIELD, order.getProperty(),
                        String.join(", ", ALLOWED.stream().sorted().toList()));
            }
            orders.add(new Sort.Order(order.getDirection(), order.getProperty()));
        }
        orders.add(TIE_BREAKER);
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(orders));
    }
}
