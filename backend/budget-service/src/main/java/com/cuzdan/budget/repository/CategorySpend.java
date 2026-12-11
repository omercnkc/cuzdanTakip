package com.cuzdan.budget.repository;

import java.math.BigDecimal;

/** Bir kategorideki toplam gider (bütçe durumu ve eşik kontrolü için; JPQL projeksiyonu). */
public interface CategorySpend {

    Long getCategoryId();

    BigDecimal getTotal();
}
