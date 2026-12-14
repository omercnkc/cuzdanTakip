package com.cuzdan.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.notification.entity.NotificationType;
import com.cuzdan.notification.messaging.IncomingEvents.AnnouncementCreated;
import com.cuzdan.notification.mail.OutgoingEmail;
import com.cuzdan.notification.messaging.IncomingEvents.BillOverdue;
import com.cuzdan.notification.messaging.IncomingEvents.BudgetThreshold;
import com.cuzdan.notification.messaging.IncomingEvents.DebtReminder;
import com.cuzdan.notification.messaging.IncomingEvents.ExpenseChanged;
import com.cuzdan.notification.messaging.IncomingEvents.ExpenseDeleted;
import com.cuzdan.notification.messaging.IncomingEvents.ExpenseShare;
import com.cuzdan.notification.messaging.IncomingEvents.GroupDebt;
import com.cuzdan.notification.messaging.IncomingEvents.MemberInvited;
import com.cuzdan.notification.messaging.IncomingEvents.SettlementResponded;
import com.cuzdan.notification.messaging.IncomingEvents.SubscriptionCharged;
import com.cuzdan.notification.messaging.IncomingEvents.UserRegistered;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Şablon metinleri, alıcı seçimi ve Türkçe biçimlendirme (veritabanı ve kuyruk olmadan). */
class NotificationTemplatesTest {

    private final NotificationTemplates templates = new NotificationTemplates();

    @Test
    void turkceTutarTarihVeAyBicimi() {
        assertThat(NotificationTemplates.money(new BigDecimal("1234567.5"), "TRY")).isEqualTo("1.234.567,50 TL");
        assertThat(NotificationTemplates.money(new BigDecimal("9.999"), null)).isEqualTo("10,00 TL");
        assertThat(NotificationTemplates.money(new BigDecimal("12"), "usd")).isEqualTo("12,00 USD");
        assertThat(NotificationTemplates.date(LocalDate.of(2026, 1, 5))).isEqualTo("05.01.2026");
        assertThat(NotificationTemplates.month(YearMonth.of(2026, 2))).isEqualTo("Şubat 2026");
        assertThat(NotificationTemplates.when(0, null)).isEqualTo("bugün");
        assertThat(NotificationTemplates.when(1, null)).isEqualTo("yarın");
        assertThat(NotificationTemplates.when(5, LocalDate.of(2026, 12, 18))).isEqualTo("5 gün sonra (18.12.2026)");
    }

    @Test
    void hosGeldinAdsizDaCalisir() {
        assertThat(templates.welcome(new UserRegistered(1L, " Ayşe ")).title()).isEqualTo("Cüzdan Takip'e hoş geldin, Ayşe!");
        assertThat(templates.welcome(new UserRegistered(1L, null)).title()).isEqualTo("Cüzdan Takip'e hoş geldin!");
    }

    @Test
    void harcamaGuncelleme_ekleyenHaricOdeyenVePayiOlanlar_odeyeneAyricaNot() {
        ExpenseChanged e = new ExpenseChanged(10L, 7L, "Ev", 1L, "Ayşe", 2L, new BigDecimal("90"), "TRY", "Fatura",
                List.of(new ExpenseShare(1L, new BigDecimal("45")), new ExpenseShare(3L, new BigDecimal("45")),
                        new ExpenseShare(3L, new BigDecimal("45"))));

        List<NotificationDraft> drafts = templates.expenseUpdated(e);

        assertThat(drafts).extracting(NotificationDraft::userId).containsExactly(3L, 2L); // 1 = ekleyen, 3 bir kez
        assertThat(drafts.get(0).message()).isEqualTo("Ayşe, “Ev” grubunda 90,00 TL tutarındaki “Fatura” "
                + "harcamasını güncelledi. Senin payın: 45,00 TL.");
        assertThat(drafts.get(1).message()).endsWith("güncelledi. Ödeyen sen olarak kaydedildi.");
        assertThat(drafts).allSatisfy(d -> {
            assertThat(d.type()).isEqualTo(NotificationType.GROUP_EXPENSE);
            assertThat(d.title()).isEqualTo("Grup harcaması güncellendi");
        });
    }

    @Test
    void silinenHarcamaKatilimcilaraGider_listeYoksaBos() {
        assertThat(templates.expenseDeleted(new ExpenseDeleted(10L, 7L, "Ev", 1L, "Ayşe", "Market",
                new BigDecimal("50"), List.of(1L, 2L)))).singleElement()
                .satisfies(d -> assertThat(d.userId()).isEqualTo(2L));
        assertThat(templates.expenseDeleted(new ExpenseDeleted(10L, 7L, "Ev", 1L, "Ayşe", "Market",
                new BigDecimal("50"), null))).isEmpty();
    }

    @Test
    void onaylananOdemeBorcluyaGider() {
        NotificationDraft d = templates.settlementResponded(new SettlementResponded(3L, 7L, "Ev", 2L, "Ayşe",
                new BigDecimal("150"), true));
        assertThat(d.userId()).isEqualTo(2L);
        assertThat(d.title()).isEqualTo("Ödemen onaylandı");
        assertThat(d.message()).isEqualTo("Ayşe, “Ev” grubundaki 150,00 TL tutarındaki ödemeni onayladı. "
                + "Bakiyen güncellendi.");
    }

    @Test
    void borcHatirlatma_tekGrupBaglantili_cokGrupTekBildirim_bosListeBildirimYok() {
        GroupDebt ev = new GroupDebt(7L, "Ev", new BigDecimal("150"), "TRY");
        GroupDebt tatil = new GroupDebt(8L, "Tatil", new BigDecimal("75.5"), "EUR");

        assertThat(templates.debtReminder(new DebtReminder(2L, List.of(ev)))).singleElement().satisfies(d -> {
            assertThat(d.message()).isEqualTo("“Ev” grubunda 150,00 TL borcun var. Ödediysen grup sayfasından "
                    + "bildirebilirsin.");
            assertThat(d.refId()).isEqualTo(7L);
        });
        assertThat(templates.debtReminder(new DebtReminder(2L, List.of(ev, tatil)))).singleElement()
                .satisfies(d -> {
                    assertThat(d.message()).isEqualTo("2 grupta borcun var: “Ev” 150,00 TL, “Tatil” 75,50 EUR.");
                    assertThat(d.refType()).isNull();
                    assertThat(d.refId()).isNull();
                });
        assertThat(templates.debtReminder(new DebtReminder(2L, List.of()))).isEmpty();
    }

    @Test
    void butceUyarisi80VeAsim100() {
        assertThat(templates.budgetThreshold(new BudgetThreshold(1L, 5L, "Market", YearMonth.of(2026, 12),
                new BigDecimal("500"), new BigDecimal("425"), new BigDecimal("85.4"), 80)).message())
                .isEqualTo("“Market” bütçende uyarı sınırını geçtin: %85 harcandı (Aralık 2026), 425,00 TL / "
                        + "500,00 TL.");
        assertThat(templates.budgetThreshold(new BudgetThreshold(1L, 5L, "Market", YearMonth.of(2026, 12),
                new BigDecimal("500"), new BigDecimal("500"), new BigDecimal("100"), 100)).title())
                .isEqualTo("Bütçe aşıldı");
        // Kategorisiz = aylık toplam bütçe: boş tırnak yazılmaz (canlı testte yakalandı)
        assertThat(templates.budgetThreshold(new BudgetThreshold(1L, 6L, null, YearMonth.of(2026, 12),
                new BigDecimal("200"), new BigDecimal("170"), new BigDecimal("85"), 80)).message())
                .isEqualTo("Aylık toplam bütçende uyarı sınırını geçtin: %85 harcandı (Aralık 2026), 170,00 TL / "
                        + "200,00 TL.");
    }

    @Test
    void abonelikVeGecikenFatura() {
        assertThat(templates.subscriptionCharged(new SubscriptionCharged(1L, 8L, "Netflix", new BigDecimal("229.99"),
                "TRY", LocalDate.of(2027, 1, 13))).message())
                .isEqualTo("“Netflix” aboneliğin için 229,99 TL gider olarak eklendi. Sonraki ödeme: 13.01.2027.");
        assertThat(templates.billOverdue(new BillOverdue(1L, 4L, "Su", new BigDecimal("80"),
                LocalDate.of(2026, 12, 10))).message())
                .isEqualTo("“Su” faturasının son ödeme tarihi 10.12.2026 idi ve henüz ödenmedi (80,00 TL).");
    }

    @Test
    void uzunMetinSutunSinirindaKesilir() {
        String longName = "x".repeat(600);
        NotificationDraft d = templates.billOverdue(new BillOverdue(1L, 4L, longName, BigDecimal.ONE,
                LocalDate.of(2026, 12, 10)));
        assertThat(d.message()).hasSize(500).endsWith("…");
    }

    @Test
    void duyuru_kapatilamayanSistemBildirimi_bosBaslikVarsayilan_uzunMetinKirpilir() {
        assertThat(templates.announcement(new AnnouncementCreated(5L, "  Planlı bakım ", " Gece erişim yok. ")))
                .isEqualTo(new BroadcastDraft(NotificationType.SYSTEM, "Planlı bakım", "Gece erişim yok."));
        assertThat(templates.announcement(new AnnouncementCreated(6L, " ", null)))
                .isEqualTo(new BroadcastDraft(NotificationType.SYSTEM, "Duyuru", ""));
        BroadcastDraft longOne = templates.announcement(new AnnouncementCreated(7L, "b".repeat(200), "m".repeat(2000)));
        assertThat(longOne.title()).hasSize(150).endsWith("…");
        assertThat(longOne.message()).hasSize(500).endsWith("…");
    }

    @Test
    void davetE_postasiYalnizcaKayitsizAdreseUretilir() {
        OutgoingEmail mail = templates.invitationEmail(
                new MemberInvited(11L, 7L, "Ev", " yeni@example.com ", null), "http://app");
        assertThat(mail.address()).isEqualTo("yeni@example.com");
        assertThat(mail.userId()).isNull();
        assertThat(mail.subject()).isEqualTo("Cüzdan Takip grup daveti");
        assertThat(mail.body()).contains("“Ev” grubuna davet edildin").contains("http://app/register");
        assertThat(templates.invitationEmail(new MemberInvited(12L, 7L, "Ev", "b@example.com", 2L), "http://app"))
                .isNull();
        assertThat(templates.invitationEmail(new MemberInvited(13L, 7L, "Ev", " ", null), "http://app")).isNull();
    }
}
