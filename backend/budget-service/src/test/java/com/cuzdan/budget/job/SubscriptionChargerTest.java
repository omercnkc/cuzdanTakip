package com.cuzdan.budget.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cuzdan.budget.entity.BillingCycle;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.Subscription;
import com.cuzdan.budget.entity.SubscriptionStatus;
import com.cuzdan.budget.entity.Transaction;
import com.cuzdan.budget.entity.TransactionSource;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.event.SubscriptionChargedEvent;
import com.cuzdan.budget.repository.SubscriptionRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.budget.service.BudgetThresholdChecker;
import com.cuzdan.budget.service.UserCacheEvictor;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class SubscriptionChargerTest {

    private static final Long USER_ID = 7L;
    private static final Long SUB_ID = 30L;

    @Mock
    private UserCacheEvictor userCaches;
    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private TransactionRepository transactionRepository;
    @Mock
    private BudgetThresholdChecker budgetThresholdChecker;

    private final List<Object> events = new ArrayList<>();
    private final List<Transaction> saved = new ArrayList<>();
    private SubscriptionCharger charger;

    @BeforeEach
    void setUp() {
        ApplicationEventPublisher publisher = events::add;
        charger = new SubscriptionCharger(subscriptionRepository, transactionRepository, budgetThresholdChecker,
                publisher, userCaches);
        AtomicLong ids = new AtomicLong(500);
        lenient().when(transactionRepository.save(any())).thenAnswer(invocation -> {
            Transaction transaction = invocation.getArgument(0);
            ReflectionTestUtils.setField(transaction, "id", ids.getAndIncrement());
            saved.add(transaction);
            return transaction;
        });
    }

    @Test
    void bugunGelenOdemeGiderYazarVeTarihiIleriAlir() {
        Subscription netflix = given(subscription("MONTHLY", "2026-12-10", null, true, "2026-12-10"));

        SubscriptionCharger.Outcome outcome = charger.charge(SUB_ID, date("2026-12-10"));

        assertThat(outcome).isEqualTo(new SubscriptionCharger.Outcome(1, false));
        Transaction expense = saved.getFirst();
        assertThat(expense.getSource()).isEqualTo(TransactionSource.SUBSCRIPTION);
        assertThat(expense.getSourceRefId()).isEqualTo(SUB_ID);
        assertThat(expense.getType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(expense.getAmount()).isEqualByComparingTo("229.99");
        assertThat(expense.getTransactionDate()).isEqualTo(date("2026-12-10"));
        assertThat(expense.getDescription()).isEqualTo("Netflix");
        assertThat(netflix.getNextBillingDate()).isEqualTo(date("2027-01-10"));
        assertThat(events).containsExactly(new SubscriptionChargedEvent(USER_ID, SUB_ID, "Netflix",
                new BigDecimal("229.99"), "TRY", date("2026-12-10"), 500L, date("2027-01-10")));
        verify(budgetThresholdChecker).check(USER_ID, List.of(date("2026-12-10")));
    }

    @Test
    void kapaliKalinanHaftalarTekTekKendiTarihleriyleYazilir() {
        // Servis 19 Kasım'dan beri çalışmadı (3 hafta): her hafta ayrı gider, ayrı olay
        Subscription gym = given(subscription("WEEKLY", "2026-11-19", null, true, "2026-11-19"));

        SubscriptionCharger.Outcome outcome = charger.charge(SUB_ID, date("2026-12-09"));

        assertThat(outcome.charges()).isEqualTo(3);
        assertThat(saved).extracting(Transaction::getTransactionDate)
                .containsExactly(date("2026-11-19"), date("2026-11-26"), date("2026-12-03"));
        assertThat(gym.getNextBillingDate()).isEqualTo(date("2026-12-10"));
        assertThat(events).hasSize(3);
        verify(budgetThresholdChecker).check(USER_ID,
                List.of(date("2026-11-19"), date("2026-11-26"), date("2026-12-03")));
    }

    @Test
    void aySonuCapasiKorunur() {
        // 31 Ekim çapası: 30 Kasım, 31 Aralık, sonra 31 Ocak (30'a kaymaz)
        Subscription subscription = given(subscription("MONTHLY", "2026-10-31", null, true, "2026-11-30"));

        charger.charge(SUB_ID, date("2026-12-31"));

        assertThat(saved).extracting(Transaction::getTransactionDate)
                .containsExactly(date("2026-11-30"), date("2026-12-31"));
        assertThat(subscription.getNextBillingDate()).isEqualTo(date("2027-01-31"));
    }

    @Test
    void otomatikGiderKapaliysaYalnizcaTarihIlerlerVeOlayGider() {
        Subscription subscription = given(subscription("MONTHLY", "2026-12-10", null, false, "2026-12-10"));

        SubscriptionCharger.Outcome outcome = charger.charge(SUB_ID, date("2026-12-10"));

        assertThat(outcome.charges()).isEqualTo(1);
        verify(transactionRepository, never()).save(any());
        verifyNoInteractions(budgetThresholdChecker);
        SubscriptionChargedEvent event = (SubscriptionChargedEvent) events.getFirst();
        assertThat(event.transactionId()).isNull();
        assertThat(event.expenseCreated()).isFalse();
        assertThat(subscription.getNextBillingDate()).isEqualTo(date("2027-01-10"));
    }

    @Test
    void bitisTarihindenOncekiDonemYazilirSonrakiYazilmazVeIptalEdilir() {
        Subscription subscription = given(subscription("MONTHLY", "2026-11-04", "2026-12-05", true, "2026-11-04"));

        SubscriptionCharger.Outcome outcome = charger.charge(SUB_ID, date("2026-12-10"));

        assertThat(outcome).isEqualTo(new SubscriptionCharger.Outcome(2, true));   // 4 Kas ve 4 Ara; 4 Oca bitişten sonra
        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.CANCELLED);
    }

    @Test
    void bitisTarihiGecmisOdemesiGelmemisAbonelikYalnizcaIptalEdilir() {
        // Bitiş 31 Ara, sıradaki ödeme 10 Oca: 1 Ocak'ta job iptal eder, ödeme yazmaz
        Subscription subscription = given(subscription("MONTHLY", "2026-12-10", "2026-12-31", true, "2026-12-11"));
        assertThat(subscription.getNextBillingDate()).isEqualTo(date("2027-01-10"));

        SubscriptionCharger.Outcome outcome = charger.charge(SUB_ID, date("2027-01-01"));

        assertThat(outcome).isEqualTo(new SubscriptionCharger.Outcome(0, true));
        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.CANCELLED);
        assertThat(events).isEmpty();
    }

    @Test
    void bitisGunuOdemesiYazilirAbonelikBugunlukAktifKalir() {
        Subscription subscription = given(subscription("MONTHLY", "2026-11-10", "2026-12-10", true, "2026-12-10"));

        SubscriptionCharger.Outcome outcome = charger.charge(SUB_ID, date("2026-12-10"));

        assertThat(outcome).isEqualTo(new SubscriptionCharger.Outcome(1, false));
        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);   // yarın iptal edilir
    }

    @Test
    void durdurulmusVeSilinmisAbonelikIslenmez() {
        Subscription paused = subscription("MONTHLY", "2026-12-10", null, true, "2026-12-10");
        paused.pause();
        given(paused);
        assertThat(charger.charge(SUB_ID, date("2026-12-10"))).isEqualTo(SubscriptionCharger.Outcome.NONE);

        when(subscriptionRepository.findById(99L)).thenReturn(Optional.empty());
        assertThat(charger.charge(99L, date("2026-12-10"))).isEqualTo(SubscriptionCharger.Outcome.NONE);

        verify(transactionRepository, never()).save(any());
        verify(budgetThresholdChecker, never()).check(anyLong(), anyCollection());
        assertThat(events).isEmpty();
    }

    // ---------- yardımcılar ----------

    private Subscription given(Subscription subscription) {
        when(subscriptionRepository.findById(SUB_ID)).thenReturn(Optional.of(subscription));
        return subscription;
    }

    /** {@code createdOn}: aboneliğin eklendiği gün; ilk ödeme o gün ya da sonraki dönem günüdür. */
    private static Subscription subscription(String cycle, String start, String end, boolean autoCreate,
                                             String createdOn) {
        Category category = Category.createForUser(USER_ID, "Dijital", TransactionType.EXPENSE, "bi-tv", "#6366f1");
        Subscription subscription = Subscription.create(USER_ID, category, "Netflix", new BigDecimal("229.99"),
                BillingCycle.valueOf(cycle), date(start), end == null ? null : date(end), 3, autoCreate,
                date(createdOn));
        ReflectionTestUtils.setField(subscription, "id", SUB_ID);
        return subscription;
    }

    private static LocalDate date(String value) {
        return LocalDate.parse(value);
    }
}
