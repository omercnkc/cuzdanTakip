package com.cuzdan.budget.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.budget.dto.request.TransactionFilter;
import com.cuzdan.budget.dto.response.TransactionListResponse;
import com.cuzdan.budget.dto.response.TransactionTotals;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.PaymentMethod;
import com.cuzdan.budget.entity.Transaction;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.TransactionMapperImpl;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

/** TransactionService.list: alanlar arası kurallar, sıralamanın temizlenmesi, sayfa + toplamın birleşmesi. */
@ExtendWith(MockitoExtension.class)
class TransactionListTest {

    private static final Long USER_ID = 7L;

    @Mock
    private UserCacheEvictor userCaches;
    @Mock
    private TransactionRepository transactionRepository;
    @Mock
    private CategoryRepository categoryRepository;

    private TransactionService service;

    @BeforeEach
    void setUp() {
        service = new TransactionService(transactionRepository, categoryRepository, new TransactionMapperImpl(),
                mock(BudgetThresholdChecker.class), Clock.systemUTC(), userCaches);
    }

    @Test
    void sayfaVeToplamAyniSpecificationIleSorgulanir() {
        Category market = Category.createForUser(1L, "Market", TransactionType.EXPENSE, "bi-cart", "#f97316");
        ReflectionTestUtils.setField(market, "id", 4L);
        Transaction tx = Transaction.createManual(USER_ID, market, TransactionType.EXPENSE, new BigDecimal("100"),
                LocalDate.of(2026, 12, 5), "Market", PaymentMethod.CARD);
        ReflectionTestUtils.setField(tx, "id", 1L);
        when(transactionRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(List.of(tx), inv.getArgument(1), 41));
        TransactionTotals totals = TransactionTotals.of(new BigDecimal("500.00"), new BigDecimal("1200.50"), 41);
        when(transactionRepository.sumTotals(any())).thenReturn(totals);

        TransactionListResponse result = service.list(USER_ID, filter(null, null, null, null),
                PageRequest.of(1, 20, Sort.by("amount")));

        ArgumentCaptor<Specification<Transaction>> pageSpec = ArgumentCaptor.captor();
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.captor();
        ArgumentCaptor<Specification<Transaction>> totalsSpec = ArgumentCaptor.captor();
        verify(transactionRepository).findAll(pageSpec.capture(), pageable.capture());
        verify(transactionRepository).sumTotals(totalsSpec.capture());

        assertThat(totalsSpec.getValue()).isSameAs(pageSpec.getValue());
        assertThat(pageable.getValue().getSort()).containsExactly(Sort.Order.asc("amount"), Sort.Order.desc("id"));
        assertThat(result.page().content()).hasSize(1);
        assertThat(result.page().page()).isEqualTo(1);
        assertThat(result.page().totalElements()).isEqualTo(41);
        assertThat(result.page().totalPages()).isEqualTo(3);
        assertThat(result.totals().net()).isEqualByComparingTo("-700.50");
    }

    @Test
    void baslangicBitistenSonraysa400() {
        assertRejected(filter(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 1), null, null),
                BudgetErrorCode.FILTER_INVALID_DATE_RANGE);
    }

    @Test
    void ikiYildanUzunAralik400() {
        assertRejected(filter(LocalDate.of(2024, 12, 1), LocalDate.of(2026, 12, 2), null, null),
                BudgetErrorCode.FILTER_DATE_RANGE_TOO_LONG);
    }

    @Test
    void tamIkiYilVeTekUcluAralikKabulEdilir() {
        stubEmptyResult();
        assertThatCode(() -> service.list(USER_ID, filter(LocalDate.of(2024, 12, 1), LocalDate.of(2026, 12, 1), null, null),
                PageRequest.of(0, 20))).doesNotThrowAnyException();
        assertThatCode(() -> service.list(USER_ID, filter(LocalDate.of(2000, 1, 1), null, null, null),
                PageRequest.of(0, 20))).doesNotThrowAnyException();
    }

    @Test
    void minTutarMaxTanBuyukse400() {
        assertRejected(filter(null, null, new BigDecimal("100"), new BigDecimal("50")),
                BudgetErrorCode.FILTER_INVALID_AMOUNT_RANGE);
    }

    @Test
    void esitMinMaxKabulEdilir() {
        stubEmptyResult();
        assertThatCode(() -> service.list(USER_ID, filter(null, null, new BigDecimal("50"), new BigDecimal("50.00")),
                PageRequest.of(0, 20))).doesNotThrowAnyException();
    }

    @Test
    void toplamlarBosSonuctaSifirdir() {
        TransactionTotals empty = TransactionTotals.of(null, null, 0);
        assertThat(empty.income()).isEqualByComparingTo("0");
        assertThat(empty.expense()).isEqualByComparingTo("0");
        assertThat(empty.net()).isEqualByComparingTo("0");
        assertThat(empty.income().scale()).isEqualTo(2);
    }

    private void assertRejected(TransactionFilter filter, ErrorCode code) {
        assertThatThrownBy(() -> service.list(USER_ID, filter, PageRequest.of(0, 20)))
                .isInstanceOf(BaseException.class)
                .satisfies(e -> assertThat(((BaseException) e).getErrorCode()).isEqualTo(code));
        verify(transactionRepository, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    private void stubEmptyResult() {
        when(transactionRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(List.of(), inv.getArgument(1), 0));
        when(transactionRepository.sumTotals(any())).thenReturn(TransactionTotals.of(null, null, 0));
    }

    private static TransactionFilter filter(LocalDate start, LocalDate end, BigDecimal min, BigDecimal max) {
        return new TransactionFilter(null, null, start, end, min, max, null, null, null);
    }
}
