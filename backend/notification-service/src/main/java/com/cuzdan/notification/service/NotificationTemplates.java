package com.cuzdan.notification.service;

import com.cuzdan.notification.entity.NotificationType;
import com.cuzdan.notification.mail.OutgoingEmail;
import com.cuzdan.notification.messaging.IncomingEvents.AnnouncementCreated;
import com.cuzdan.notification.messaging.IncomingEvents.BillDue;
import com.cuzdan.notification.messaging.IncomingEvents.BillOverdue;
import com.cuzdan.notification.messaging.IncomingEvents.BudgetThreshold;
import com.cuzdan.notification.messaging.IncomingEvents.DebtReminder;
import com.cuzdan.notification.messaging.IncomingEvents.ExpenseChanged;
import com.cuzdan.notification.messaging.IncomingEvents.ExpenseDeleted;
import com.cuzdan.notification.messaging.IncomingEvents.ExpenseShare;
import com.cuzdan.notification.messaging.IncomingEvents.GroupDebt;
import com.cuzdan.notification.messaging.IncomingEvents.MemberInvited;
import com.cuzdan.notification.messaging.IncomingEvents.MemberJoined;
import com.cuzdan.notification.messaging.IncomingEvents.MemberLeft;
import com.cuzdan.notification.messaging.IncomingEvents.MonthlySummary;
import com.cuzdan.notification.messaging.IncomingEvents.SettlementCreated;
import com.cuzdan.notification.messaging.IncomingEvents.SettlementResponded;
import com.cuzdan.notification.messaging.IncomingEvents.SubscriptionCharged;
import com.cuzdan.notification.messaging.IncomingEvents.SubscriptionReminder;
import com.cuzdan.notification.messaging.IncomingEvents.UserRegistered;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Her olay tipi için Türkçe bildirim şablonu (plan §5.2 A1–A17): olaydan kime hangi başlık ve metnin gideceğini
 * üretir. Veritabanına ve tercihlere dokunmaz (onlar {@link NotificationDispatcher}'da); bu yüzden saf ve
 * birim testle sınanır. Tutarlar Türkçe biçimde ({@code 1.234,56 TL}), tarihler {@code gg.aa.yyyy}.
 * Grup ve kayıt adları tırnak içinde yazılır: ekler ("grubuna", "faturası") addan bağımsız kalır.
 */
@Component
public class NotificationTemplates {

    static final String REF_GROUP = "GROUP";
    static final String REF_INVITATION = "GROUP_INVITATION";
    static final String REF_BUDGET = "BUDGET";
    static final String REF_SUBSCRIPTION = "SUBSCRIPTION";
    static final String REF_BILL = "BILL";

    private static final Locale TR = Locale.forLanguageTag("tr-TR");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", TR);
    private static final int TITLE_MAX = 150;
    private static final int MESSAGE_MAX = 500;

    // ---------- auth ----------

    /** A1 */
    public NotificationDraft welcome(UserRegistered e) {
        String name = e.firstName() == null || e.firstName().isBlank() ? "" : ", " + e.firstName().strip();
        return draft(e.userId(), NotificationType.SYSTEM, "Cüzdan Takip'e hoş geldin" + name + "!",
                "Gelir ve giderlerini ekleyerek başlayabilir, kategorilere bütçe koyabilir, arkadaşlarınla grup "
                        + "kurup ortak harcamaları bölüşebilirsin.", null, null);
    }

    /** A4: admin duyurusu; başlık ve metin adminin yazdığı gibi (sığmazsa kırpılır), bağlantı yok. */
    public BroadcastDraft announcement(AnnouncementCreated e) {
        String title = e.title() == null || e.title().isBlank() ? "Duyuru" : e.title().strip();
        String message = e.message() == null ? "" : e.message().strip();
        return new BroadcastDraft(NotificationType.SYSTEM, clip(title, TITLE_MAX), clip(message, MESSAGE_MAX));
    }

    // ---------- grup üyeliği ----------

    /** A5: kayıtlı olmayan e-postaya giden davette uygulama içi bildirim yok. */
    public List<NotificationDraft> invited(MemberInvited e) {
        if (e.inviteeUserId() == null) {
            return List.of();
        }
        return List.of(draft(e.inviteeUserId(), NotificationType.GROUP_INVITE, "Grup daveti",
                q(e.groupName()) + " grubuna davet edildin. Davetler sayfasından kabul edebilir ya da reddedebilirsin.",
                REF_INVITATION, e.invitationId()));
    }

    /**
     * A5 e-postası: davet edilen henüz kayıtlı değilse uygulama içi bildirim alamaz; davet adresine e-posta gider
     * (tercih yok: kullanıcı değil). Kayıtlıysa null: e-postası normal bildirim yolundan, tercihine göre gider.
     */
    public OutgoingEmail invitationEmail(MemberInvited e, String appUrl) {
        if (e.inviteeUserId() != null || e.inviteeEmail() == null || e.inviteeEmail().isBlank()) {
            return null;
        }
        return OutgoingEmail.toAddress(e.inviteeEmail().strip(), "Cüzdan Takip grup daveti",
                "Merhaba,\n\n" + q(e.groupName()) + " grubuna davet edildin. Cüzdan Takip ile arkadaşlarınla ortak "
                        + "harcamaları bölüşebilir, kimin kime ne kadar borcu olduğunu görebilirsin.\n\n"
                        + "Bu e-posta adresiyle kayıt olduğunda davet hesabında görünür: " + appUrl + "/register\n"
                        + "Davet 7 gün geçerlidir.");
    }

    /** A6: diğer üyelere. */
    public List<NotificationDraft> joined(MemberJoined e) {
        String message = e.displayName() + ", " + q(e.groupName()) + " grubuna katıldı.";
        return toEach(e.memberIds(), e.userId(), id -> draft(id, NotificationType.GROUP_MEMBER, "Gruba yeni üye",
                message, REF_GROUP, e.groupId()));
    }

    /** A6: kalanlara bilgi; çıkarılan kişiye ayrıca "çıkarıldın". */
    public List<NotificationDraft> left(MemberLeft e) {
        String message = e.displayName() + (e.removed() ? " " + q(e.groupName()) + " grubundan çıkarıldı."
                : ", " + q(e.groupName()) + " grubundan ayrıldı.");
        List<NotificationDraft> drafts = new ArrayList<>(toEach(e.memberIds(), e.userId(),
                id -> draft(id, NotificationType.GROUP_MEMBER, "Gruptan ayrılan üye", message, REF_GROUP,
                        e.groupId())));
        if (e.removed()) {
            // Artık üye değil: grup sayfasını açamaz, bu yüzden bağlantı yok
            drafts.add(draft(e.userId(), NotificationType.GROUP_MEMBER, "Gruptan çıkarıldın",
                    q(e.groupName()) + " grubundan çıkarıldın. Geçmiş harcamalardaki payların kişisel giderlerinde "
                            + "kalmaya devam eder.", null, null));
        }
        return drafts;
    }

    // ---------- grup harcamaları ----------

    /** A7: harcamayı ekleyen hariç payı olan ve ödeyen herkese, kendi payıyla. */
    public List<NotificationDraft> expenseCreated(ExpenseChanged e) {
        return expenseChanged(e, "Yeni grup harcaması", "ekledi");
    }

    /** A8 */
    public List<NotificationDraft> expenseUpdated(ExpenseChanged e) {
        return expenseChanged(e, "Grup harcaması güncellendi", "güncelledi");
    }

    private List<NotificationDraft> expenseChanged(ExpenseChanged e, String title, String verb) {
        Set<Long> recipients = new LinkedHashSet<>();
        List<ExpenseShare> shares = e.shares() == null ? List.of() : e.shares();
        shares.forEach(s -> recipients.add(s.userId()));
        recipients.add(e.paidByUserId());
        String base = e.actorName() + ", " + q(e.groupName()) + " grubunda " + money(e.amount(), e.currency())
                + " tutarındaki " + q(e.description()) + " harcamasını " + verb + ".";
        return toEach(recipients, e.actorId(), id -> {
            BigDecimal share = shares.stream().filter(s -> id.equals(s.userId())).map(ExpenseShare::amount)
                    .filter(Objects::nonNull).findFirst().orElse(BigDecimal.ZERO);
            StringBuilder message = new StringBuilder(base);
            if (share.signum() > 0) {
                message.append(" Senin payın: ").append(money(share, e.currency())).append('.');
            }
            if (id.equals(e.paidByUserId())) {
                message.append(" Ödeyen sen olarak kaydedildi.");
            }
            return draft(id, NotificationType.GROUP_EXPENSE, title, message.toString(), REF_GROUP, e.groupId());
        });
    }

    /** A9: silinen harcamanın katılımcılarına (silen hariç). */
    public List<NotificationDraft> expenseDeleted(ExpenseDeleted e) {
        String message = e.actorName() + ", " + q(e.groupName()) + " grubundaki " + money(e.amount(), null)
                + " tutarındaki " + q(e.description()) + " harcamasını sildi. Bu harcamadan gelen payın kişisel "
                + "giderlerinden kaldırıldı.";
        return toEach(e.participantIds(), e.actorId(), id -> draft(id, NotificationType.GROUP_EXPENSE,
                "Grup harcaması silindi", message, REF_GROUP, e.groupId()));
    }

    // ---------- borç kapatma ----------

    /** A10: alacaklıya, onay beklediğini bildirir. */
    public NotificationDraft settlementCreated(SettlementCreated e) {
        return draft(e.toUserId(), NotificationType.SETTLEMENT, "Ödeme onayın bekleniyor",
                e.fromName() + ", " + q(e.groupName()) + " grubunda sana " + money(e.amount(), null)
                        + " ödediğini bildirdi. Ödemeyi aldıysan onayla, almadıysan reddet.",
                REF_GROUP, e.groupId());
    }

    /** A11: borçluya sonuç. */
    public NotificationDraft settlementResponded(SettlementResponded e) {
        String amount = money(e.amount(), null);
        return e.confirmed()
                ? draft(e.fromUserId(), NotificationType.SETTLEMENT, "Ödemen onaylandı",
                        e.toName() + ", " + q(e.groupName()) + " grubundaki " + amount
                                + " tutarındaki ödemeni onayladı. Bakiyen güncellendi.", REF_GROUP, e.groupId())
                : draft(e.fromUserId(), NotificationType.SETTLEMENT, "Ödemen reddedildi",
                        e.toName() + ", " + q(e.groupName()) + " grubundaki " + amount
                                + " tutarındaki ödemeni reddetti. Bakiyen değişmedi.", REF_GROUP, e.groupId());
    }

    /** A12: haftalık; birden çok grup tek bildirimde toplanır. */
    public List<NotificationDraft> debtReminder(DebtReminder e) {
        List<GroupDebt> groups = e.groups() == null ? List.of() : e.groups();
        if (groups.isEmpty()) {
            return List.of();
        }
        if (groups.size() == 1) {
            GroupDebt g = groups.getFirst();
            return List.of(draft(e.userId(), NotificationType.DEBT_REMINDER, "Borç hatırlatması",
                    q(g.groupName()) + " grubunda " + money(g.amount(), g.currency())
                            + " borcun var. Ödediysen grup sayfasından bildirebilirsin.", REF_GROUP, g.groupId()));
        }
        String list = groups.stream().map(g -> q(g.groupName()) + " " + money(g.amount(), g.currency()))
                .collect(Collectors.joining(", "));
        return List.of(draft(e.userId(), NotificationType.DEBT_REMINDER, "Borç hatırlatması",
                groups.size() + " grupta borcun var: " + list + ".", null, null));
    }

    // ---------- bütçe, abonelik, fatura, özet ----------

    /** A13: kategorisiz bütçe aylık toplam bütçedir (categoryName null gelir). */
    public NotificationDraft budgetThreshold(BudgetThreshold e) {
        String label = e.categoryName() == null || e.categoryName().isBlank() ? "Aylık toplam" : q(e.categoryName());
        String spent = money(e.spentAmount(), null) + " / " + money(e.limitAmount(), null);
        String period = e.period() == null ? "" : " (" + month(e.period()) + ")";
        return e.alertLevel() >= 100
                ? draft(e.userId(), NotificationType.BUDGET_ALERT, "Bütçe aşıldı",
                        label + " bütçeni aştın: %" + percent(e.percent()) + " harcandı" + period
                                + ", " + spent + ".", REF_BUDGET, e.budgetId())
                // "%85'ine / %90'ına": ek sayıya göre değişir; bu yüzden eksiz "%85 harcandı" yazılır
                : draft(e.userId(), NotificationType.BUDGET_ALERT, "Bütçe uyarısı",
                        label + " bütçende uyarı sınırını geçtin: %" + percent(e.percent())
                                + " harcandı" + period + ", " + spent + ".", REF_BUDGET, e.budgetId());
    }

    /** A14 */
    public NotificationDraft subscriptionCharged(SubscriptionCharged e) {
        String next = e.nextBillingDate() == null ? "" : " Sonraki ödeme: " + date(e.nextBillingDate()) + ".";
        return draft(e.userId(), NotificationType.SUBSCRIPTION, "Abonelik ödemesi eklendi",
                q(e.name()) + " aboneliğin için " + money(e.amount(), e.currency()) + " gider olarak eklendi." + next,
                REF_SUBSCRIPTION, e.subscriptionId());
    }

    /** A15 */
    public NotificationDraft subscriptionReminder(SubscriptionReminder e) {
        return draft(e.userId(), NotificationType.SUBSCRIPTION, "Abonelik yenileniyor",
                q(e.name()) + " aboneliğin " + when(e.daysLeft(), e.billingDate()) + " yenilenecek ("
                        + money(e.amount(), e.currency()) + ").", REF_SUBSCRIPTION, e.subscriptionId());
    }

    /** A16 */
    public NotificationDraft billDue(BillDue e) {
        return draft(e.userId(), NotificationType.BILL, "Fatura son ödeme günü yaklaşıyor",
                q(e.name()) + " faturasının son ödeme günü " + when(e.daysLeft(), e.dueDate()) + " ("
                        + money(e.amount(), null) + ").", REF_BILL, e.billId());
    }

    /** A16 */
    public NotificationDraft billOverdue(BillOverdue e) {
        return draft(e.userId(), NotificationType.BILL, "Fatura gecikti",
                q(e.name()) + " faturasının son ödeme tarihi " + date(e.dueDate()) + " idi ve henüz ödenmedi ("
                        + money(e.amount(), null) + ").", REF_BILL, e.billId());
    }

    /** A17 */
    public NotificationDraft monthlySummary(MonthlySummary e) {
        String m = month(e.period());
        return draft(e.userId(), NotificationType.MONTHLY_SUMMARY, m + " özetin hazır",
                m + " ayında " + money(e.totalIncome(), null) + " gelir, " + money(e.totalExpense(), null)
                        + " gider; net " + money(e.net(), null) + " (" + e.transactionCount() + " işlem).",
                null, null);
    }

    // ---------- yardımcılar ----------

    /** Her alıcıya bir taslak; olayı yapan kişi ve null kimlikler atlanır, aynı kişi iki kez almaz. */
    private static List<NotificationDraft> toEach(Iterable<Long> userIds, Long except,
                                                  java.util.function.Function<Long, NotificationDraft> make) {
        if (userIds == null) {
            return List.of();
        }
        Set<Long> seen = new LinkedHashSet<>();
        for (Long id : userIds) {
            if (id != null && !id.equals(except)) {
                seen.add(id);
            }
        }
        return seen.stream().map(make).toList();
    }

    private static NotificationDraft draft(Long userId, NotificationType type, String title, String message,
                                           String refType, Long refId) {
        // ref ikisi birlikte: biri eksikse bağlantı hiç verilmez (şemadaki CHECK ile aynı kural)
        boolean hasRef = refType != null && refId != null;
        return new NotificationDraft(userId, type, clip(title, TITLE_MAX), clip(message, MESSAGE_MAX),
                hasRef ? refType : null, hasRef ? refId : null);
    }

    static String money(BigDecimal amount, String currency) {
        DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(TR));
        String value = format.format(amount == null ? BigDecimal.ZERO : amount.setScale(2, RoundingMode.HALF_UP));
        return value + " " + (currency == null || currency.isBlank() || "TRY".equalsIgnoreCase(currency)
                ? "TL" : currency.toUpperCase(Locale.ROOT));
    }

    static String percent(BigDecimal value) {
        return value == null ? "0" : value.setScale(0, RoundingMode.HALF_UP).toPlainString();
    }

    static String date(LocalDate date) {
        return date == null ? "-" : DATE.format(date);
    }

    /** "Kasım 2026" */
    static String month(YearMonth period) {
        return period == null ? "Geçen ay" : MONTH.format(period);
    }

    /** "bugün", "yarın", "3 gün sonra (15.12.2026)" */
    static String when(int daysLeft, LocalDate date) {
        return switch (daysLeft) {
            case 0 -> "bugün";
            case 1 -> "yarın";
            default -> daysLeft + " gün sonra (" + date(date) + ")";
        };
    }

    private static String q(String text) {
        return "“" + (text == null ? "" : text.strip()) + "”";
    }

    private static String clip(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
