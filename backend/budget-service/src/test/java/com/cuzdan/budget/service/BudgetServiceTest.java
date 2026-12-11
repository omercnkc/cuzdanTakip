package com.cuzdan.budget.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.budget.dto.request.BudgetCreateRequest;
import com.cuzdan.budget.dto.response.BudgetCopyResponse;
import com.cuzdan.budget.dto.response.BudgetStatusResponse;
import com.cuzdan.budget.dto.response.BudgetStatusResponse.Level;
import com.cuzdan.budget.entity.Budget;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.BudgetMapperImpl;
import com.cuzdan.budget.repository.BudgetRepository;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.CategorySpend;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.ConflictException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class BudgetServiceTest {

    private static final Long USER_ID = 7L;
    /** UTC 30 Kasım 22:00 = İstanbul'da 1 Aralık 01:00: "bu ay" Aralık olmalı. */
    private static final Instant NOW = Instant.parse("2026-11-30T22:00:00Z");
    private static final YearMonth DECEMBER = YearMonth.parse("2026-12");
    private static final YearMonth NOVEMBER = YearMonth.parse("2026-11");

    @Mock
    private UserCacheEvictor userCaches;
    @Mock
    private BudgetRepository budgetRepository;
    @Mock
    private TransactionRepository transactionRepository;
    @Mock
    private CategoryRepository categoryRepository;

    private BudgetService service;

    private final Category market = category(4L, "Market", TransactionType.EXPENSE, true);
    private final Category transport = category(8L, "Ulaşım", TransactionType.EXPENSE, true);
    private final Category oldOne = category(30L, "Eski", TransactionType.EXPENSE, false);
    private final Category salary = category(1L, "Maaş", TransactionType.INCOME, true);

    @BeforeEach
    void setUp() {
        service = new BudgetService(budgetRepository, transactionRepository, new ExpenseCategories(categoryRepository),
                new BudgetMapperImpl(), Clock.fixed(NOW, ZoneOffset.UTC), userCaches);
    }

    // ---------- seviye ----------

    @ParameterizedTest(name = "harcanan {0} / limit {1}, eşik %{2} → {3}")
    @CsvSource({
            "0, 1000, 80, NORMAL",
            "799.99, 1000, 80, NORMAL",
            "799.60, 1000, 80, NORMAL",     // %79,96 → "80.0" görünür ama eşik altı
            "800.00, 1000, 80, WARNING",
            "1000.00, 1000, 80, WARNING",   // limit dolu ama aşılmadı
            "1000.01, 1000, 80, EXCEEDED",
            "500, 1000, 50, WARNING",
            "999.99, 1000, 100, NORMAL",
            "1000, 1000, 100, WARNING"
    })
    void seviyeTamDegerlerleBelirlenir(String spent, String limit, int threshold, Level expected) {
        assertThat(BudgetService.level(new BigDecimal(spent), new BigDecimal(limit), threshold)).isEqualTo(expected);
    }

    // ---------- status ----------

    @Test
    void durumToplamVeKategoriBazindaHesaplanir() {
        Budget total = budget(1L, null, DECEMBER, "5000");
        Budget marketBudget = budget(2L, market, DECEMBER, "1500");
        Budget transportBudget = budget(3L, transport, DECEMBER, "400");
        when(budgetRepository.findByPeriod(USER_ID, LocalDate.parse("2026-12-01")))
                .thenReturn(List.of(total, marketBudget, transportBudget));
        when(transactionRepository.sumExpensesByCategory(USER_ID, LocalDate.parse("2026-12-01"),
                LocalDate.parse("2026-12-31")))
                .thenReturn(List.of(spend(4L, "1234.56"), spend(5L, "900.00"), spend(11L, "100.00")));

        List<BudgetStatusResponse> status = service.status(USER_ID, null);   // varsayılan: İstanbul'a göre Aralık

        BudgetStatusResponse t = status.get(0);
        assertThat(t.category()).isNull();
        assertThat(t.spent()).hasToString("2234.56");
        assertThat(t.remaining()).hasToString("2765.44");
        assertThat(t.percent()).hasToString("44.7");
        assertThat(t.level()).isEqualTo(Level.NORMAL);

        BudgetStatusResponse m = status.get(1);
        assertThat(m.spent()).hasToString("1234.56");
        assertThat(m.percent()).hasToString("82.3");
        assertThat(m.level()).isEqualTo(Level.WARNING);
        assertThat(m.period()).isEqualTo(DECEMBER);

        // Harcaması olmayan kategori
        BudgetStatusResponse u = status.get(2);
        assertThat(u.spent()).hasToString("0.00");
        assertThat(u.remaining()).hasToString("400.00");
        assertThat(u.percent()).hasToString("0.0");
    }

    @Test
    void asimdaKalanNegatifYuzde100UstuNegatif() {
        when(budgetRepository.findByPeriod(USER_ID, LocalDate.parse("2026-12-01")))
                .thenReturn(List.of(budget(2L, market, DECEMBER, "1000")));
        when(transactionRepository.sumExpensesByCategory(any(), any(), any()))
                .thenReturn(List.of(spend(4L, "1250.00")));

        BudgetStatusResponse s = service.status(USER_ID, DECEMBER).getFirst();

        assertThat(s.remaining()).hasToString("-250.00");
        assertThat(s.percent()).hasToString("125.0");
        assertThat(s.level()).isEqualTo(Level.EXCEEDED);
    }

    @Test
    void butceYoksaGiderSorgusuYapilmaz() {
        when(budgetRepository.findByPeriod(any(), any())).thenReturn(List.of());

        assertThat(service.status(USER_ID, DECEMBER)).isEmpty();
        verify(transactionRepository, never()).sumExpensesByCategory(any(), any(), any());
    }

    // ---------- create ----------

    @Test
    void ayniAyaIkinciButce409KategoriAdiyla() {
        when(categoryRepository.findVisibleById(4L, USER_ID)).thenReturn(Optional.of(market));
        when(budgetRepository.existsFor(USER_ID, LocalDate.parse("2026-12-01"), 4L)).thenReturn(true);
        when(budgetRepository.existsFor(USER_ID, LocalDate.parse("2026-12-01"), null)).thenReturn(true);

        assertThatThrownBy(() -> service.create(USER_ID, new BudgetCreateRequest(4L, DECEMBER, BigDecimal.TEN, null)))
                .isInstanceOf(ConflictException.class).hasMessage("Market için bu ayda zaten bir bütçe var");
        assertThatThrownBy(() -> service.create(USER_ID, new BudgetCreateRequest(null, DECEMBER, BigDecimal.TEN, null)))
                .isInstanceOf(ConflictException.class).hasMessage("Toplam bütçe için bu ayda zaten bir bütçe var");
        verify(budgetRepository, never()).save(any());
    }

    @Test
    void toplamButceKategoriSorgulamaz() {
        when(budgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = service.create(USER_ID, new BudgetCreateRequest(null, DECEMBER, new BigDecimal("5000"), null));

        assertThat(response.category()).isNull();
        assertThat(response.alertThreshold()).isEqualTo(80);
        assertThat(response.period()).isEqualTo(DECEMBER);
        verify(categoryRepository, never()).findVisibleById(any(), any());
    }

    @Test
    void gelirVePasifKategoriyeButceKonmaz() {
        when(categoryRepository.findVisibleById(1L, USER_ID)).thenReturn(Optional.of(salary));
        when(categoryRepository.findVisibleById(30L, USER_ID)).thenReturn(Optional.of(oldOne));

        assertError(() -> service.create(USER_ID, new BudgetCreateRequest(1L, DECEMBER, BigDecimal.TEN, null)),
                BusinessException.class, BudgetErrorCode.BUDGET_CATEGORY_NOT_EXPENSE);
        assertError(() -> service.create(USER_ID, new BudgetCreateRequest(30L, DECEMBER, BigDecimal.TEN, null)),
                BusinessException.class, BudgetErrorCode.CATEGORY_INACTIVE);
    }

    // ---------- copy ----------

    @Test
    void kopyalamaVarOlaniVePasifKategoriyiAtlar() {
        when(budgetRepository.findByPeriod(USER_ID, LocalDate.parse("2026-11-01"))).thenReturn(List.of(
                budget(1L, null, NOVEMBER, "5000"),
                budget(2L, market, NOVEMBER, "1500"),       // hedefte zaten var → atlanır
                budget(3L, transport, NOVEMBER, "400"),
                budget(4L, oldOne, NOVEMBER, "100")));      // pasif → atlanır
        when(budgetRepository.findByPeriod(USER_ID, LocalDate.parse("2026-12-01")))
                .thenReturn(List.of(budget(9L, market, DECEMBER, "2000")));
        when(budgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        BudgetCopyResponse response = service.copy(USER_ID, null, null);   // Kasım → Aralık (İstanbul)

        assertThat(response.copied()).isEqualTo(2);
        assertThat(response.skipped()).isEqualTo(2);
        verify(budgetRepository, times(2)).save(any());
    }

    @Test
    void ayniAyaKopyalama400() {
        assertError(() -> service.copy(USER_ID, DECEMBER, DECEMBER), BaseException.class,
                BudgetErrorCode.BUDGET_COPY_SAME_PERIOD);
    }

    // ---------- yardımcılar ----------

    private static CategorySpend spend(Long categoryId, String total) {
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

    private static Budget budget(Long id, Category category, YearMonth period, String limit) {
        Budget budget = Budget.create(USER_ID, category, period, new BigDecimal(limit), 80);
        ReflectionTestUtils.setField(budget, "id", id);
        return budget;
    }

    private static Category category(Long id, String name, TransactionType type, boolean active) {
        Category category = Category.createForUser(USER_ID, name, type, "bi-tag", "#22c55e");
        ReflectionTestUtils.setField(category, "id", id);
        if (!active) {
            category.deactivate();
        }
        return category;
    }

    private static void assertError(ThrowingCallable call, Class<? extends BaseException> type, BudgetErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(type)
                .satisfies(e -> assertThat(((BaseException) e).getErrorCode()).isEqualTo(code));
    }
}
