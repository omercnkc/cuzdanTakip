package com.cuzdan.budget.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.budget.dto.request.SubscriptionRequest;
import com.cuzdan.budget.dto.response.SubscriptionListResponse;
import com.cuzdan.budget.dto.response.SubscriptionResponse;
import com.cuzdan.budget.entity.BillingCycle;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.Subscription;
import com.cuzdan.budget.entity.SubscriptionStatus;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.SubscriptionMapperImpl;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.SubscriptionRepository;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class SubscriptionServiceTest {

    private static final Long USER_ID = 7L;
    /** UTC 22:30 = İstanbul'da ertesi gün 01:30: "bugün" 2026-12-11 olmalı, 2026-12-10 değil. */
    private static final Instant NOW = Instant.parse("2026-12-10T22:30:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-12-11");

    @Mock
    private UserCacheEvictor userCaches;
    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private CategoryRepository categoryRepository;

    private SubscriptionService service;

    private final Category digital = category(30L, "Dijital", TransactionType.EXPENSE, true);
    private final Category salary = category(1L, "Maaş", TransactionType.INCOME, true);
    private final Category inactive = category(31L, "Eski", TransactionType.EXPENSE, false);

    @BeforeEach
    void setUp() {
        service = new SubscriptionService(subscriptionRepository, new ExpenseCategories(categoryRepository),
                new SubscriptionMapperImpl(),
                Clock.fixed(NOW, ZoneOffset.UTC), userCaches);
    }

    // ---------- create ----------

    @Test
    void olusturmaBugunuIstanbulTakvimindenAlir() {
        when(categoryRepository.findVisibleById(30L, USER_ID)).thenReturn(Optional.of(digital));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Her ayın 11'i: UTC'ye göre bugün 10 Aralık olsaydı ilk ödeme 11 Aralık; İstanbul'a göre bugün 11 → yine 11
        SubscriptionResponse eleventh = service.create(USER_ID, request("2026-01-11", null, 30L));
        assertThat(eleventh.nextBillingDate()).isEqualTo(TODAY);

        // Her ayın 10'u: UTC'ye göre bugün olurdu; İstanbul'da 10 Aralık geçti → 10 Ocak
        SubscriptionResponse tenth = service.create(USER_ID, request("2026-01-10", null, 30L));
        assertThat(tenth.nextBillingDate()).isEqualTo("2027-01-10");
    }

    @Test
    void olusturmaVarsayilanlariUygular() {
        when(categoryRepository.findVisibleById(30L, USER_ID)).thenReturn(Optional.of(digital));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        SubscriptionResponse response = service.create(USER_ID, request("2026-12-20", null, 30L));

        assertThat(response.status()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(response.reminderDaysBefore()).isEqualTo(3);
        assertThat(response.autoCreateExpense()).isTrue();
        assertThat(response.category().name()).isEqualTo("Dijital");
        assertThat(response.monthlyCost()).hasToString("229.99");
    }

    @Test
    void bitisBaslangictanOnceIse400() {
        assertError(() -> service.create(USER_ID, request("2026-12-20", "2026-12-19", 30L)),
                BaseException.class, BudgetErrorCode.SUBSCRIPTION_END_BEFORE_START);
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void gelirKategorisiSecilemez() {
        when(categoryRepository.findVisibleById(1L, USER_ID)).thenReturn(Optional.of(salary));

        assertError(() -> service.create(USER_ID, request("2026-12-20", null, 1L)),
                BusinessException.class, BudgetErrorCode.SUBSCRIPTION_CATEGORY_NOT_EXPENSE);
    }

    @Test
    void pasifVeyaGorunmeyenKategoriSecilemez() {
        when(categoryRepository.findVisibleById(31L, USER_ID)).thenReturn(Optional.of(inactive));
        when(categoryRepository.findVisibleById(99L, USER_ID)).thenReturn(Optional.empty());

        assertError(() -> service.create(USER_ID, request("2026-12-20", null, 31L)),
                BusinessException.class, BudgetErrorCode.CATEGORY_INACTIVE);
        assertError(() -> service.create(USER_ID, request("2026-12-20", null, 99L)),
                ResourceNotFoundException.class, BudgetErrorCode.CATEGORY_NOT_FOUND);
    }

    // ---------- update ----------

    @Test
    void kategoriDegismiyorsaPasifOlmasiSorunDegil() {
        Subscription existing = subscription(5L, inactive, SubscriptionStatus.ACTIVE);
        when(subscriptionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(existing));

        SubscriptionResponse response = service.update(USER_ID, 5L, request("2026-12-20", null, 31L));

        assertThat(response.category().id()).isEqualTo(31L);
        verify(categoryRepository, never()).findVisibleById(any(), any());
    }

    @Test
    void iptalEdilmisAbonelikGuncellenemez() {
        when(subscriptionRepository.findByIdAndUserId(5L, USER_ID))
                .thenReturn(Optional.of(subscription(5L, digital, SubscriptionStatus.CANCELLED)));

        assertError(() -> service.update(USER_ID, 5L, request("2026-12-20", null, 30L)),
                ConflictException.class, BudgetErrorCode.SUBSCRIPTION_CANCELLED);
    }

    @Test
    void baskasininAboneligi404() {
        when(subscriptionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.empty());

        assertError(() -> service.get(USER_ID, 5L), ResourceNotFoundException.class,
                BudgetErrorCode.SUBSCRIPTION_NOT_FOUND);
        assertError(() -> service.changeStatus(USER_ID, 5L, SubscriptionStatus.PAUSED),
                ResourceNotFoundException.class, BudgetErrorCode.SUBSCRIPTION_NOT_FOUND);
        assertError(() -> service.delete(USER_ID, 5L), ResourceNotFoundException.class,
                BudgetErrorCode.SUBSCRIPTION_NOT_FOUND);
    }

    // ---------- changeStatus ----------

    @Test
    void durdurDevamIptal() {
        Subscription s = subscription(5L, digital, SubscriptionStatus.ACTIVE);
        when(subscriptionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(s));

        assertThat(service.changeStatus(USER_ID, 5L, SubscriptionStatus.PAUSED).status())
                .isEqualTo(SubscriptionStatus.PAUSED);
        assertThat(service.changeStatus(USER_ID, 5L, SubscriptionStatus.ACTIVE).status())
                .isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(service.changeStatus(USER_ID, 5L, SubscriptionStatus.PAUSED).status())
                .isEqualTo(SubscriptionStatus.PAUSED);
        assertThat(service.changeStatus(USER_ID, 5L, SubscriptionStatus.CANCELLED).status())
                .isEqualTo(SubscriptionStatus.CANCELLED);
    }

    @Test
    void devamEdinceSonrakiOdemeBugundenItibarenHesaplanir() {
        Subscription s = subscription(5L, digital, SubscriptionStatus.PAUSED);
        ReflectionTestUtils.setField(s, "nextBillingDate", LocalDate.parse("2026-08-31"));
        when(subscriptionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(s));

        SubscriptionResponse response = service.changeStatus(USER_ID, 5L, SubscriptionStatus.ACTIVE);

        // Çapa 2026-01-31: Eylül–Kasım dönemleri ücretlendirilmez, sıradaki 31 Aralık
        assertThat(response.nextBillingDate()).isEqualTo("2026-12-31");
    }

    @ParameterizedTest
    @EnumSource(value = SubscriptionStatus.class, names = {"ACTIVE", "PAUSED"})
    void iptalEdilmisAbonelikBaskaDurumaGecemez(SubscriptionStatus target) {
        when(subscriptionRepository.findByIdAndUserId(5L, USER_ID))
                .thenReturn(Optional.of(subscription(5L, digital, SubscriptionStatus.CANCELLED)));

        assertError(() -> service.changeStatus(USER_ID, 5L, target), ConflictException.class,
                BudgetErrorCode.SUBSCRIPTION_CANCELLED);
    }

    @ParameterizedTest
    @EnumSource(SubscriptionStatus.class)
    void ayniDurumaGecisHataDegil(SubscriptionStatus status) {
        Subscription s = subscription(5L, digital, status);
        LocalDate next = s.getNextBillingDate();
        when(subscriptionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(s));

        SubscriptionResponse response = service.changeStatus(USER_ID, 5L, status);

        assertThat(response.status()).isEqualTo(status);
        assertThat(response.nextBillingDate()).isEqualTo(next);
    }

    @Test
    void bitisTarihiGecmisAbonelikDevamEttirilemez() {
        Subscription s = subscription(5L, digital, SubscriptionStatus.PAUSED);
        ReflectionTestUtils.setField(s, "endDate", TODAY.minusDays(1));
        when(subscriptionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(s));

        assertError(() -> service.changeStatus(USER_ID, 5L, SubscriptionStatus.ACTIVE), BusinessException.class,
                BudgetErrorCode.SUBSCRIPTION_ENDED);
        assertThat(s.getStatus()).isEqualTo(SubscriptionStatus.PAUSED);
    }

    @Test
    void bitisTarihiBugunseDevamEdebilir() {
        Subscription s = subscription(5L, digital, SubscriptionStatus.PAUSED);
        ReflectionTestUtils.setField(s, "endDate", TODAY);
        when(subscriptionRepository.findByIdAndUserId(5L, USER_ID)).thenReturn(Optional.of(s));

        assertThat(service.changeStatus(USER_ID, 5L, SubscriptionStatus.ACTIVE).status())
                .isEqualTo(SubscriptionStatus.ACTIVE);
    }

    // ---------- list ----------

    @Test
    void toplamlarYalnizcaAktiflerdenFiltreSadeceListeyiDaraltir() {
        Subscription monthly = subscription(1L, digital, SubscriptionStatus.ACTIVE);                      // 229,99/ay
        Subscription weekly = withCycle(subscription(2L, digital, SubscriptionStatus.ACTIVE), BillingCycle.WEEKLY,
                "100.00");                                                                                  // 5200/yıl
        Subscription yearly = withCycle(subscription(3L, digital, SubscriptionStatus.ACTIVE), BillingCycle.YEARLY,
                "1000.00");                                                                                 // 1000/yıl
        Subscription paused = subscription(4L, digital, SubscriptionStatus.PAUSED);
        Subscription cancelled = subscription(5L, digital, SubscriptionStatus.CANCELLED);
        when(subscriptionRepository.findByUserIdOrderByNextBillingDateAscIdAsc(USER_ID))
                .thenReturn(List.of(monthly, weekly, yearly, paused, cancelled));

        SubscriptionListResponse all = service.list(USER_ID, null);
        // 2759,88 + 5200 + 1000 = 8959,88 → /12 = 746,656… → 746,66
        assertThat(all.yearlyTotal()).hasToString("8959.88");
        assertThat(all.monthlyTotal()).hasToString("746.66");
        assertThat(all.activeCount()).isEqualTo(3);
        assertThat(all.items()).hasSize(5);

        SubscriptionListResponse onlyPaused = service.list(USER_ID, SubscriptionStatus.PAUSED);
        assertThat(onlyPaused.items()).extracting(SubscriptionResponse::id).containsExactly(4L);
        assertThat(onlyPaused.yearlyTotal()).hasToString("8959.88");
    }

    @Test
    void aboneligiOlmayanKullanicidaToplamlarSifir() {
        when(subscriptionRepository.findByUserIdOrderByNextBillingDateAscIdAsc(USER_ID)).thenReturn(List.of());

        SubscriptionListResponse response = service.list(USER_ID, null);

        assertThat(response.items()).isEmpty();
        assertThat(response.monthlyTotal()).hasToString("0.00");
        assertThat(response.yearlyTotal()).hasToString("0.00");
    }

    @Test
    void yaklasanlarBugunePlusGunIleSorgulanir() {
        when(subscriptionRepository.findUpcoming(USER_ID, SubscriptionStatus.ACTIVE, TODAY.plusDays(7)))
                .thenReturn(List.of(subscription(1L, digital, SubscriptionStatus.ACTIVE)));

        assertThat(service.upcoming(USER_ID, 7)).hasSize(1);
    }

    // ---------- yardımcılar ----------

    private static SubscriptionRequest request(String start, String end, Long categoryId) {
        return new SubscriptionRequest("Netflix", categoryId, new BigDecimal("229.99"), BillingCycle.MONTHLY,
                LocalDate.parse(start), end == null ? null : LocalDate.parse(end), null, null);
    }

    private static Subscription subscription(Long id, Category category, SubscriptionStatus status) {
        Subscription s = Subscription.create(USER_ID, category, "Netflix", new BigDecimal("229.99"),
                BillingCycle.MONTHLY, LocalDate.parse("2026-01-31"), null, 3, true, TODAY);
        ReflectionTestUtils.setField(s, "id", id);
        ReflectionTestUtils.setField(s, "status", status);
        return s;
    }

    private static Subscription withCycle(Subscription s, BillingCycle cycle, String amount) {
        ReflectionTestUtils.setField(s, "billingCycle", cycle);
        ReflectionTestUtils.setField(s, "amount", new BigDecimal(amount));
        return s;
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
