package com.cuzdan.budget.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.budget.entity.Budget;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.event.BudgetThresholdExceededEvent;
import com.cuzdan.budget.repository.BudgetRepository;
import com.cuzdan.budget.repository.CategorySpend;
import com.cuzdan.budget.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class BudgetThresholdCheckerTest {

    private static final Long USER_ID = 7L;
    private static final LocalDate DATE = LocalDate.parse("2026-12-10");
    private static final LocalDate DEC_1 = LocalDate.parse("2026-12-01");

    @Mock
    private BudgetRepository budgetRepository;
    @Mock
    private TransactionRepository transactionRepository;

    private final List<Object> published = new ArrayList<>();
    private BudgetThresholdChecker checker;

    private final Category market = category(4L, "Market");

    @BeforeEach
    void setUp() {
        ApplicationEventPublisher publisher = published::add;
        checker = new BudgetThresholdChecker(budgetRepository, transactionRepository, publisher);
    }

    @Test
    void esigeUlasincaBirKezUyarirSonraTekrarlamaz() {
        Budget budget = budget(market, "1000", 80);
        givenBudgets(budget);

        spend("4", "799.99");
        checker.check(USER_ID, DATE);
        assertThat(published).isEmpty();
        assertThat(budget.getLastAlertLevel()).isZero();

        spend("4", "800.00");
        checker.check(USER_ID, DATE);
        assertThat(published).hasSize(1);
        assertThat(budget.getLastAlertLevel()).isEqualTo(80);

        spend("4", "950.00");   // hâlâ eşik ile limit arası: aynı uyarı tekrar gitmez
        checker.check(USER_ID, DATE);
        assertThat(published).hasSize(1);
    }

    @Test
    void limitAsilincaIkinciUyari() {
        Budget budget = budget(market, "1000", 80);
        ReflectionTestUtils.setField(budget, "lastAlertLevel", 80);
        givenBudgets(budget);
        spend("4", "1000.01");

        checker.check(USER_ID, DATE);

        BudgetThresholdExceededEvent event = onlyEvent();
        assertThat(event.alertLevel()).isEqualTo(100);
        assertThat(event.exceeded()).isTrue();
        assertThat(budget.getLastAlertLevel()).isEqualTo(100);
    }

    @Test
    void limitTamDoluysaHenuzAsilmadi() {
        Budget budget = budget(market, "1000", 80);
        ReflectionTestUtils.setField(budget, "lastAlertLevel", 80);
        givenBudgets(budget);
        spend("4", "1000.00");

        checker.check(USER_ID, DATE);

        assertThat(published).isEmpty();   // ekranda WARNING (sarı): renk ile bildirim aynı kural
    }

    @Test
    void sifirdanDogrudanAsimdaTekUyari() {
        Budget budget = budget(market, "1000", 80);
        givenBudgets(budget);
        spend("4", "1500.00");

        checker.check(USER_ID, DATE);

        assertThat(published).hasSize(1);
        assertThat(onlyEvent().alertLevel()).isEqualTo(100);
    }

    @Test
    void harcamaDusuncSeviyeSessizceIndirilirYenidenAsilincaUyarir() {
        Budget budget = budget(market, "1000", 80);
        ReflectionTestUtils.setField(budget, "lastAlertLevel", 100);
        givenBudgets(budget);

        spend("4", "500.00");   // gider silindi
        checker.check(USER_ID, DATE);
        assertThat(published).isEmpty();
        assertThat(budget.getLastAlertLevel()).isZero();

        spend("4", "850.00");
        checker.check(USER_ID, DATE);
        assertThat(onlyEvent().alertLevel()).isEqualTo(80);
    }

    @Test
    void asimdanEsikAraliginaDusunceSeviye80() {
        Budget budget = budget(market, "1000", 80);
        ReflectionTestUtils.setField(budget, "lastAlertLevel", 100);
        givenBudgets(budget);
        spend("4", "900.00");

        checker.check(USER_ID, DATE);

        assertThat(published).isEmpty();
        assertThat(budget.getLastAlertLevel()).isEqualTo(80);   // limit yeniden aşılırsa 100 uyarısı tekrar gider
    }

    @Test
    void toplamButceTumGiderlereKategoriButcesiKendiKategorisineBakar() {
        Budget total = budget(null, "1000", 80);
        Budget marketBudget = budget(market, "1000", 80);
        givenBudgets(total, marketBudget);
        when(transactionRepository.sumExpensesByCategory(any(), any(), any()))
                .thenReturn(List.of(row(4L, "300.00"), row(5L, "600.00")));

        checker.check(USER_ID, DATE);

        BudgetThresholdExceededEvent event = onlyEvent();
        assertThat(event.categoryId()).isNull();
        assertThat(event.categoryName()).isNull();
        assertThat(event.spentAmount()).hasToString("900.00");
        assertThat(marketBudget.getLastAlertLevel()).isZero();
    }

    @Test
    void olayIcerigi() {
        Budget budget = budget(market, "1500", 75);
        ReflectionTestUtils.setField(budget, "id", 42L);
        givenBudgets(budget);
        spend("4", "1234.56");

        checker.check(USER_ID, DATE);

        assertThat(onlyEvent()).isEqualTo(new BudgetThresholdExceededEvent(USER_ID, 42L, 4L, "Market",
                YearMonth.parse("2026-12"), new BigDecimal("1500.00"), new BigDecimal("1234.56"),
                new BigDecimal("82.3"), 75));
    }

    @Test
    void esik100IseLimitDolunca100VeAsimdaTekrarYok() {
        Budget budget = budget(market, "1000", 100);
        givenBudgets(budget);

        spend("4", "1000.00");
        checker.check(USER_ID, DATE);
        assertThat(onlyEvent().alertLevel()).isEqualTo(100);

        spend("4", "1200.00");
        checker.check(USER_ID, DATE);
        assertThat(published).hasSize(1);
    }

    @Test
    void butceYoksaGiderSorgusuYapilmaz() {
        when(budgetRepository.findByPeriodForUpdate(USER_ID, DEC_1)).thenReturn(List.of());

        checker.check(USER_ID, DATE);

        verify(transactionRepository, never()).sumExpensesByCategory(any(), any(), any());
    }

    @Test
    void aylarTekilVeEskidenYeniyeKontrolEdilir() {
        when(budgetRepository.findByPeriodForUpdate(any(), any())).thenReturn(List.of());

        checker.check(USER_ID, List.of(LocalDate.parse("2027-01-15"), DATE, LocalDate.parse("2026-12-31")));

        InOrder order = inOrder(budgetRepository);
        order.verify(budgetRepository).findByPeriodForUpdate(USER_ID, DEC_1);
        order.verify(budgetRepository).findByPeriodForUpdate(USER_ID, LocalDate.parse("2027-01-01"));
        order.verifyNoMoreInteractions();
    }

    // ---------- yardımcılar ----------

    private BudgetThresholdExceededEvent onlyEvent() {
        assertThat(published).hasSize(1);
        return (BudgetThresholdExceededEvent) published.getFirst();
    }

    private void givenBudgets(Budget... budgets) {
        when(budgetRepository.findByPeriodForUpdate(USER_ID, DEC_1)).thenReturn(List.of(budgets));
    }

    private void spend(String categoryId, String total) {
        when(transactionRepository.sumExpensesByCategory(USER_ID, DEC_1, LocalDate.parse("2026-12-31")))
                .thenReturn(List.of(row(Long.valueOf(categoryId), total)));
    }

    private static CategorySpend row(Long categoryId, String total) {
        return new CategorySpend() {
            @Override
            public Long getCategoryId() {
                return categoryId;
            }

            @Override
            public BigDecimal getTotal() {
                return new BigDecimal(total);
            }
        };
    }

    private static Budget budget(Category category, String limit, int threshold) {
        return Budget.create(USER_ID, category, YearMonth.parse("2026-12"), new BigDecimal(limit), threshold);
    }

    private static Category category(Long id, String name) {
        Category category = Category.createForUser(USER_ID, name, TransactionType.EXPENSE, "bi-tag", "#22c55e");
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }
}
