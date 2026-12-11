package com.cuzdan.budget.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class BudgetTest {

    private final Category market = category(4L);

    @Test
    void donemAyinIlkGunuOlarakSaklanir() {
        Budget budget = Budget.create(7L, market, YearMonth.parse("2026-12"), new BigDecimal("1500"), 80);

        assertThat(budget.getPeriod()).isEqualTo(LocalDate.parse("2026-12-01"));
        assertThat(budget.getPeriodMonth()).isEqualTo(YearMonth.parse("2026-12"));
        assertThat(budget.getLimitAmount()).hasToString("1500.00");
        assertThat(budget.getLastAlertLevel()).isZero();
        assertThat(budget.categoryKey()).isEqualTo(4L);
    }

    @Test
    void toplamButceninAnahtariSifir() {
        assertThat(Budget.create(7L, null, YearMonth.parse("2026-12"), BigDecimal.TEN, 80).categoryKey()).isZero();
    }

    @Test
    void guncellemeUyariSeviyesiniSifirlar() {
        Budget budget = Budget.create(7L, market, YearMonth.parse("2026-12"), new BigDecimal("1000"), 80);
        ReflectionTestUtils.setField(budget, "lastAlertLevel", 80);

        budget.update(new BigDecimal("2000.5"), 90);

        assertThat(budget.getLimitAmount()).hasToString("2000.50");
        assertThat(budget.getAlertThreshold()).isEqualTo(90);
        assertThat(budget.getLastAlertLevel()).isZero();
    }

    @Test
    void kopyaUyariGecmisiniTasimaz() {
        Budget november = Budget.create(7L, market, YearMonth.parse("2026-11"), new BigDecimal("1500"), 75);
        ReflectionTestUtils.setField(november, "lastAlertLevel", 100);

        Budget december = november.copyTo(YearMonth.parse("2026-12"));

        assertThat(december.getPeriod()).isEqualTo("2026-12-01");
        assertThat(december.getCategory()).isSameAs(market);
        assertThat(december.getLimitAmount()).hasToString("1500.00");
        assertThat(december.getAlertThreshold()).isEqualTo(75);
        assertThat(december.getLastAlertLevel()).isZero();
        assertThat(december.getUserId()).isEqualTo(7L);
    }

    private static Category category(Long id) {
        Category category = Category.createForUser(7L, "Market", TransactionType.EXPENSE, "bi-cart", "#22C55E");
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }
}
