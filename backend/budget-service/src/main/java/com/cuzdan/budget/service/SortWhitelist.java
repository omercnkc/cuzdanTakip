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
 * Sayfalı listelerde sıralama beyaz listesi (plan §15). İstemcinin gönderdiği alan adı doğrudan sorguya
 * gitmez: listede yoksa 400 döner. Böylece hatalı alan adı 500'e, iç alanlara göre sıralama (ör. userId)
 * bilgi sızıntısına dönüşmez. Eşit değerli kayıtlar sayfalar arasında yer değiştirmesin diye sona id eklenir.
 */
final class SortWhitelist {

    private final Set<String> allowed;
    private final Sort defaultSort;
    private final Sort.Order tieBreaker;

    SortWhitelist(Set<String> allowed, Sort defaultSort, Sort.Order tieBreaker) {
        this.allowed = Set.copyOf(allowed);
        this.defaultSort = defaultSort;
        this.tieBreaker = tieBreaker;
    }

    Set<String> allowed() {
        return allowed;
    }

    Pageable sanitize(Pageable pageable) {
        Sort requested = pageable.getSort().isSorted() ? pageable.getSort() : defaultSort;
        List<Sort.Order> orders = new ArrayList<>();
        for (Sort.Order order : requested) {
            if (!allowed.contains(order.getProperty())) {
                throw new BaseException(BudgetErrorCode.INVALID_SORT_FIELD, order.getProperty(),
                        String.join(", ", allowed.stream().sorted().toList()));
            }
            orders.add(new Sort.Order(order.getDirection(), order.getProperty()));
        }
        orders.add(tieBreaker);
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(orders));
    }
}
