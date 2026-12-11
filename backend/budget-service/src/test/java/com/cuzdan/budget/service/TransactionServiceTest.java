package com.cuzdan.budget.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.cuzdan.budget.dto.request.TransactionRequest;
import com.cuzdan.budget.dto.response.CategorySummary;
import com.cuzdan.budget.dto.response.TransactionResponse;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.PaymentMethod;
import com.cuzdan.budget.entity.Transaction;
import com.cuzdan.budget.entity.TransactionSource;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.TransactionMapperImpl;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ErrorCode;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    private static final Long USER_ID = 7L;
    private static final Instant NOW = Instant.parse("2026-12-10T09:30:00Z");
    private static final LocalDate DATE = LocalDate.of(2026, 12, 5);

    @Mock
    private UserCacheEvictor userCaches;
    @Mock
    private TransactionRepository transactionRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private BudgetThresholdChecker budgetThresholdChecker;

    private TransactionService service;

    private final Category market = category(4L, null, "Market", TransactionType.EXPENSE, true);
    private final Category salary = category(1L, null, "Maaş", TransactionType.INCOME, true);
    private final Category inactiveOwn = category(20L, USER_ID, "Eski", TransactionType.EXPENSE, false);

    @BeforeEach
    void setUp() {
        service = new TransactionService(transactionRepository, categoryRepository, new TransactionMapperImpl(),
                budgetThresholdChecker, Clock.fixed(NOW, ZoneOffset.UTC), userCaches);
    }

    // ---------- create ----------

    @Test
    void createManualKayitOlusturur() {
        when(categoryRepository.findVisibleById(4L, USER_ID)).thenReturn(Optional.of(market));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> withId(inv.getArgument(0), 1021L));

        TransactionResponse result = service.create(USER_ID, request(TransactionType.EXPENSE, 4L, "845.5", "  Haftalık market "));

        assertThat(result).isEqualTo(new TransactionResponse(1021L, TransactionType.EXPENSE,
                new CategorySummary(4L, "Market", "bi-tag", "#22C55E"),
                new BigDecimal("845.50"), "TRY", DATE, "Haftalık market", PaymentMethod.CARD,
                TransactionSource.MANUAL, null, true));
    }

    @Test
    void createBosAciklamaNullOlarakSaklanir() {
        when(categoryRepository.findVisibleById(4L, USER_ID)).thenReturn(Optional.of(market));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> withId(inv.getArgument(0), 1L));

        assertThat(service.create(USER_ID, request(TransactionType.EXPENSE, 4L, "10", "   ")).description()).isNull();
    }

    @Test
    void createGorunmeyenKategoride404() {
        when(categoryRepository.findVisibleById(99L, USER_ID)).thenReturn(Optional.empty());

        assertError(() -> service.create(USER_ID, request(TransactionType.EXPENSE, 99L, "10", null)),
                ResourceNotFoundException.class, BudgetErrorCode.CATEGORY_NOT_FOUND);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void createTipUyusmazligında422() {
        when(categoryRepository.findVisibleById(1L, USER_ID)).thenReturn(Optional.of(salary));

        assertError(() -> service.create(USER_ID, request(TransactionType.EXPENSE, 1L, "10", null)),
                BusinessException.class, BudgetErrorCode.CATEGORY_TYPE_MISMATCH);
    }

    @Test
    void createPasifKategoride422() {
        when(categoryRepository.findVisibleById(20L, USER_ID)).thenReturn(Optional.of(inactiveOwn));

        assertError(() -> service.create(USER_ID, request(TransactionType.EXPENSE, 20L, "10", null)),
                BusinessException.class, BudgetErrorCode.CATEGORY_INACTIVE);
    }

    // ---------- get ----------

    @Test
    void getBaskasininYaDaSilinmisKaydinda404() {
        // Repository sorgusu userId ve deleted_at koşulunu içerir; ikisi için de boş döner
        when(transactionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.empty());

        assertError(() -> service.get(USER_ID, 5L), ResourceNotFoundException.class, BudgetErrorCode.TRANSACTION_NOT_FOUND);
    }

    // ---------- update ----------

    @Test
    void updateAlanlariVeKategoriyiDegistirir() {
        Transaction tx = manual(5L, market);
        Category bills = category(5L, null, "Fatura", TransactionType.EXPENSE, true);
        when(transactionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(tx));
        when(categoryRepository.findVisibleById(5L, USER_ID)).thenReturn(Optional.of(bills));

        TransactionResponse result = service.update(USER_ID, 5L, request(TransactionType.EXPENSE, 5L, "120", "Elektrik"));

        assertThat(result.category().name()).isEqualTo("Fatura");
        assertThat(result.amount()).isEqualByComparingTo("120.00");
        assertThat(result.description()).isEqualTo("Elektrik");
        verify(transactionRepository, never()).save(any()); // dirty checking
    }

    @Test
    void updateKategoriDegismiyorsaPasifKategoriKabulEdilir() {
        Transaction tx = manual(5L, inactiveOwn);
        when(transactionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(tx));

        TransactionResponse result = service.update(USER_ID, 5L, request(TransactionType.EXPENSE, 20L, "15", "düzeltildi"));

        assertThat(result.description()).isEqualTo("düzeltildi");
        verify(categoryRepository, never()).findVisibleById(anyLong(), anyLong());
    }

    @Test
    void updatePasifKategoriyeGecilemez() {
        Transaction tx = manual(5L, market);
        when(transactionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(tx));
        when(categoryRepository.findVisibleById(20L, USER_ID)).thenReturn(Optional.of(inactiveOwn));

        assertError(() -> service.update(USER_ID, 5L, request(TransactionType.EXPENSE, 20L, "15", null)),
                BusinessException.class, BudgetErrorCode.CATEGORY_INACTIVE);
    }

    @Test
    void updateTipDegisirkenKategoriUyumuKontrolEdilir() {
        Transaction tx = manual(5L, market);
        when(transactionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(tx));

        // Kategori aynı (Market, EXPENSE) ama tip INCOME'a çevrilmek isteniyor
        assertError(() -> service.update(USER_ID, 5L, request(TransactionType.INCOME, 4L, "15", null)),
                BusinessException.class, BudgetErrorCode.CATEGORY_TYPE_MISMATCH);
    }

    @ParameterizedTest
    @EnumSource(value = TransactionSource.class, names = {"SUBSCRIPTION", "GROUP"})
    void otomatikKayitlarDuzenlenemezVeSilinemez(TransactionSource source) {
        Transaction tx = manual(5L, market);
        ReflectionTestUtils.setField(tx, "source", source);
        ReflectionTestUtils.setField(tx, "sourceRefId", 300L);
        when(transactionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(tx));

        assertError(() -> service.update(USER_ID, 5L, request(TransactionType.EXPENSE, 4L, "15", null)),
                ConflictException.class, BudgetErrorCode.TRANSACTION_NOT_EDITABLE);
        // Mesajda ham enum adı (GROUP) değil, kullanıcıya uygun Türkçe ad geçer
        assertThatThrownBy(() -> service.update(USER_ID, 5L, request(TransactionType.EXPENSE, 4L, "15", null)))
                .hasMessageContaining(source.label()).hasMessageNotContaining(source.name());
        assertError(() -> service.delete(USER_ID, 5L), ConflictException.class, BudgetErrorCode.TRANSACTION_NOT_EDITABLE);
        assertThat(tx.getDeletedAt()).isNull();
        assertThat(service.get(USER_ID, 5L).editable()).isFalse();
    }

    // ---------- delete ----------

    @Test
    void deleteSoftDeleteYapar() {
        Transaction tx = manual(5L, market);
        when(transactionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(tx));

        service.delete(USER_ID, 5L);

        assertThat(tx.getDeletedAt()).isEqualTo(NOW);
        verify(transactionRepository, never()).delete(any(Transaction.class));
    }

    @Test
    void deleteBaskasininKaydinda404() {
        when(transactionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.empty());

        assertError(() -> service.delete(USER_ID, 5L), ResourceNotFoundException.class, BudgetErrorCode.TRANSACTION_NOT_FOUND);
    }

    // ---------- bütçe eşiği (3.6) ----------

    @Test
    void giderEkleninceEsikKontrolEdilirGelirdeEdilmez() {
        when(categoryRepository.findVisibleById(4L, USER_ID)).thenReturn(Optional.of(market));
        when(categoryRepository.findVisibleById(1L, USER_ID)).thenReturn(Optional.of(salary));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> withId(inv.getArgument(0), 1L));

        service.create(USER_ID, request(TransactionType.EXPENSE, 4L, "10", null));
        verify(budgetThresholdChecker).check(USER_ID, DATE);

        service.create(USER_ID, request(TransactionType.INCOME, 1L, "10", null));
        verifyNoMoreInteractions(budgetThresholdChecker);
    }

    @Test
    void guncellemeEskiVeYeniAyiKontrolEder() {
        Transaction tx = manual(5L, market);   // 2026-12-05 gider
        when(transactionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(tx));

        service.update(USER_ID, 5L, new TransactionRequest(TransactionType.EXPENSE, 4L, new BigDecimal("10"),
                LocalDate.parse("2027-01-02"), null, null));

        verify(budgetThresholdChecker).check(USER_ID, List.of(DATE, LocalDate.parse("2027-01-02")));
    }

    @Test
    void giderGelireCevrilinceYalnizcaEskiAyKontrolEdilir() {
        Transaction tx = manual(5L, market);
        when(transactionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(tx));
        when(categoryRepository.findVisibleById(1L, USER_ID)).thenReturn(Optional.of(salary));

        service.update(USER_ID, 5L, request(TransactionType.INCOME, 1L, "10", null));

        verify(budgetThresholdChecker).check(USER_ID, List.of(DATE));
    }

    @Test
    void giderSilinceSeviyeDusurulebilsinDiyeKontrolEdilir() {
        when(transactionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(manual(5L, market)));

        service.delete(USER_ID, 5L);

        verify(budgetThresholdChecker).check(USER_ID, DATE);
    }

    // ---------- yardımcılar ----------

    private static void assertError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call,
                                    Class<? extends BaseException> type, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(type)
                .satisfies(e -> assertThat(((BaseException) e).getErrorCode()).isEqualTo(code));
    }

    private static TransactionRequest request(TransactionType type, Long categoryId, String amount, String description) {
        return new TransactionRequest(type, categoryId, new BigDecimal(amount), DATE, description, PaymentMethod.CARD);
    }

    private static Transaction manual(Long id, Category category) {
        return withId(Transaction.createManual(USER_ID, category, category.getType(), new BigDecimal("50"), DATE,
                "eski", PaymentMethod.CASH), id);
    }

    private static Category category(Long id, Long userId, String name, TransactionType type, boolean active) {
        Category category = Category.createForUser(1L, name, type, "bi-tag", "#22c55e");
        ReflectionTestUtils.setField(category, "userId", userId);
        ReflectionTestUtils.setField(category, "id", id);
        if (!active) {
            category.deactivate();
        }
        return category;
    }

    private static <T> T withId(T entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }
}
