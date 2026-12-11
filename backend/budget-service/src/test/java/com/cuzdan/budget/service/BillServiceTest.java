package com.cuzdan.budget.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.budget.dto.request.BillFilter;
import com.cuzdan.budget.dto.request.BillPayRequest;
import com.cuzdan.budget.dto.request.BillRequest;
import com.cuzdan.budget.dto.response.BillPayResponse;
import com.cuzdan.budget.dto.response.BillResponse;
import com.cuzdan.budget.entity.Bill;
import com.cuzdan.budget.entity.BillRecurrence;
import com.cuzdan.budget.entity.BillStatus;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.PaymentMethod;
import com.cuzdan.budget.entity.Transaction;
import com.cuzdan.budget.entity.TransactionSource;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.BillMapperImpl;
import com.cuzdan.budget.repository.BillRepository;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class BillServiceTest {

    private static final Long USER_ID = 7L;
    /** UTC 21:30 = İstanbul'da ertesi gün 00:30. */
    private static final Instant NOW = Instant.parse("2026-12-10T21:30:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-12-11");

    @Mock
    private UserCacheEvictor userCaches;
    @Mock
    private BillRepository billRepository;
    @Mock
    private TransactionRepository transactionRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private BudgetThresholdChecker budgetThresholdChecker;

    private BillService service;
    private final AtomicLong ids = new AtomicLong(100);

    private final Category electricity = category(40L, "Elektrik", TransactionType.EXPENSE, true);
    private final Category salary = category(1L, "Maaş", TransactionType.INCOME, true);

    @BeforeEach
    void setUp() {
        service = new BillService(billRepository, transactionRepository, new ExpenseCategories(categoryRepository),
                new BillMapperImpl(), budgetThresholdChecker, Clock.fixed(NOW, ZoneOffset.UTC), userCaches);
    }

    // ---------- create / update ----------

    @Test
    void olusturmaDurumuIstanbulBugunuIleTuretir() {
        when(categoryRepository.findVisibleById(40L, USER_ID)).thenReturn(Optional.of(electricity));
        when(billRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // UTC'ye göre bugün 10 Aralık; İstanbul'da 11 → 10 Aralık son günlü fatura gecikmiş
        assertThat(service.create(USER_ID, request("2026-12-10", null)).status()).isEqualTo(BillStatus.OVERDUE);
        BillResponse pending = service.create(USER_ID, request("2026-12-11", null));
        assertThat(pending.status()).isEqualTo(BillStatus.PENDING);
        assertThat(pending.recurrence()).isEqualTo(BillRecurrence.NONE);
    }

    @Test
    void gelirKategorisiSecilemez() {
        when(categoryRepository.findVisibleById(1L, USER_ID)).thenReturn(Optional.of(salary));

        assertError(() -> service.create(USER_ID, new BillRequest("X", 1L, BigDecimal.TEN, TODAY, null)),
                BusinessException.class, BudgetErrorCode.BILL_CATEGORY_NOT_EXPENSE);
    }

    @Test
    void odenmisFaturaGuncellenemez() {
        Bill bill = paid(bill(5L, "2026-12-20", BillRecurrence.NONE));
        when(billRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(bill));

        assertError(() -> service.update(USER_ID, 5L, request("2026-12-25", null)), ConflictException.class,
                BudgetErrorCode.BILL_ALREADY_PAID);
    }

    @Test
    void baskasininFaturasi404() {
        when(billRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.empty());

        assertError(() -> service.get(USER_ID, 5L), ResourceNotFoundException.class, BudgetErrorCode.BILL_NOT_FOUND);
        assertError(() -> service.pay(USER_ID, 5L, BillPayRequest.EMPTY), ResourceNotFoundException.class,
                BudgetErrorCode.BILL_NOT_FOUND);
        assertError(() -> service.delete(USER_ID, 5L), ResourceNotFoundException.class,
                BudgetErrorCode.BILL_NOT_FOUND);
    }

    // ---------- pay ----------

    @Test
    void bosGovdeyleOdemeBugunVeFaturaTutari() {
        Bill bill = bill(5L, "2026-12-20", BillRecurrence.NONE);
        when(billRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(bill));
        stubTransactionSave();

        BillPayResponse response = service.pay(USER_ID, 5L, BillPayRequest.EMPTY);

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(captor.capture());
        Transaction expense = captor.getValue();
        assertThat(expense.getSource()).isEqualTo(TransactionSource.BILL);
        assertThat(expense.getSourceRefId()).isEqualTo(5L);
        assertThat(expense.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(expense.getCategory()).isSameAs(electricity);
        assertThat(expense.getAmount()).hasToString("845.50");
        assertThat(expense.getTransactionDate()).isEqualTo(TODAY);
        assertThat(expense.getDescription()).isEqualTo("Elektrik");
        assertThat(expense.isEditable()).isTrue();

        assertThat(response.transactionId()).isEqualTo(expense.getId());
        assertThat(response.bill().status()).isEqualTo(BillStatus.PAID);
        assertThat(response.bill().paidAmount()).hasToString("845.50");
        assertThat(response.bill().paidTransactionId()).isEqualTo(expense.getId());
        assertThat(response.nextBill()).isNull();
        verify(billRepository, never()).save(any());
        verify(budgetThresholdChecker).check(USER_ID, TODAY);   // ödeme bir gider: bütçe eşiği kontrol edilir
    }

    @Test
    void farkliTutarTarihVeYontemleOdeme() {
        Bill bill = bill(5L, "2026-12-01", BillRecurrence.NONE);   // gecikmiş fatura da ödenebilir
        when(billRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(bill));
        stubTransactionSave();

        BillPayResponse response = service.pay(USER_ID, 5L,
                new BillPayRequest(new BigDecimal("870.25"), LocalDate.parse("2026-12-09"), PaymentMethod.CARD));

        assertThat(response.bill().paidAmount()).hasToString("870.25");
        assertThat(response.bill().paidDate()).isEqualTo("2026-12-09");
        assertThat(response.bill().amount()).hasToString("845.50");
        verify(budgetThresholdChecker).check(USER_ID, LocalDate.parse("2026-12-09"));
    }

    @Test
    void aylikFaturaOdenincesonrakiAyAcilir() {
        Bill bill = bill(5L, "2026-12-31", BillRecurrence.MONTHLY);
        when(billRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(bill));
        stubTransactionSave();
        when(billRepository.save(any())).thenAnswer(inv -> withId(inv.getArgument(0), 6L));

        BillPayResponse response = service.pay(USER_ID, 5L, BillPayRequest.EMPTY);

        assertThat(response.nextBill()).isNotNull();
        assertThat(response.nextBill().id()).isEqualTo(6L);
        assertThat(response.nextBill().dueDate()).isEqualTo("2027-01-31");
        assertThat(response.nextBill().status()).isEqualTo(BillStatus.PENDING);
    }

    @Test
    void gelecekTarihliOdeme400() {
        when(billRepository.findByIdAndUserId(5L, USER_ID))
                .thenReturn(Optional.of(bill(5L, "2026-12-20", BillRecurrence.NONE)));

        assertError(() -> service.pay(USER_ID, 5L, new BillPayRequest(null, TODAY.plusDays(1), null)),
                BaseException.class, BudgetErrorCode.BILL_PAID_DATE_IN_FUTURE);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void odenmisFaturaTekrarOdenemez() {
        when(billRepository.findByIdAndUserId(5L, USER_ID))
                .thenReturn(Optional.of(paid(bill(5L, "2026-12-20", BillRecurrence.MONTHLY))));

        assertError(() -> service.pay(USER_ID, 5L, BillPayRequest.EMPTY), ConflictException.class,
                BudgetErrorCode.BILL_ALREADY_PAID);
        verify(transactionRepository, never()).save(any());
        verify(billRepository, never()).save(any());
    }

    // ---------- list ----------

    @Test
    void listeTarihAraligiVeSiralamaDenetlenir() {
        assertError(() -> service.list(USER_ID, new BillFilter(null, TODAY, TODAY.minusDays(1)), PageRequest.of(0, 20)),
                BaseException.class, BudgetErrorCode.FILTER_INVALID_DATE_RANGE);
        assertError(() -> service.list(USER_ID, new BillFilter(null, TODAY, TODAY.plusYears(3)), PageRequest.of(0, 20)),
                BaseException.class, BudgetErrorCode.FILTER_DATE_RANGE_TOO_LONG);
        assertError(() -> service.list(USER_ID, new BillFilter(null, null, null),
                PageRequest.of(0, 20, Sort.by("userId"))), BaseException.class, BudgetErrorCode.INVALID_SORT_FIELD);
    }

    @Test
    void varsayilanSiralamaSonOdemeTarihiArtanSonraId() {
        assertThat(BillService.SORTS.sanitize(PageRequest.of(1, 10)).getSort())
                .containsExactly(Sort.Order.asc("dueDate"), Sort.Order.asc("id"));
        assertThat(BillService.SORTS.sanitize(PageRequest.of(0, 10, Sort.by(Sort.Order.desc("paidDate")))).getSort())
                .containsExactly(Sort.Order.desc("paidDate"), Sort.Order.asc("id"));
    }

    // ---------- yardımcılar ----------

    private void stubTransactionSave() {
        when(transactionRepository.save(any())).thenAnswer(inv -> withId(inv.getArgument(0), ids.incrementAndGet()));
    }

    private static <T> T withId(T entity, long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }

    private static BillRequest request(String dueDate, BillRecurrence recurrence) {
        return new BillRequest("Elektrik", 40L, new BigDecimal("845.50"), LocalDate.parse(dueDate), recurrence);
    }

    private Bill bill(long id, String dueDate, BillRecurrence recurrence) {
        return withId(Bill.create(USER_ID, electricity, "Elektrik", new BigDecimal("845.50"), LocalDate.parse(dueDate),
                recurrence, TODAY), id);
    }

    private static Bill paid(Bill bill) {
        bill.pay(bill.getAmount(), TODAY, 1L);
        return bill;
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
