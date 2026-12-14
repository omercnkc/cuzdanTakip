package com.cuzdan.notification.messaging;

import com.cuzdan.common.event.EventEnvelope;
import com.cuzdan.common.messaging.ConsumerQueue;
import com.cuzdan.common.messaging.IdempotentEventProcessor;
import com.cuzdan.notification.client.AuthUserClient;
import com.cuzdan.notification.mail.MailProperties;
import com.cuzdan.notification.messaging.IncomingEvents.AnnouncementCreated;
import com.cuzdan.notification.messaging.IncomingEvents.BillDue;
import com.cuzdan.notification.messaging.IncomingEvents.BillOverdue;
import com.cuzdan.notification.messaging.IncomingEvents.BudgetThreshold;
import com.cuzdan.notification.messaging.IncomingEvents.DebtReminder;
import com.cuzdan.notification.messaging.IncomingEvents.ExpenseChanged;
import com.cuzdan.notification.messaging.IncomingEvents.ExpenseDeleted;
import com.cuzdan.notification.messaging.IncomingEvents.MemberInvited;
import com.cuzdan.notification.messaging.IncomingEvents.MemberJoined;
import com.cuzdan.notification.messaging.IncomingEvents.MemberLeft;
import com.cuzdan.notification.messaging.IncomingEvents.MonthlySummary;
import com.cuzdan.notification.messaging.IncomingEvents.SettlementCreated;
import com.cuzdan.notification.messaging.IncomingEvents.SettlementResponded;
import com.cuzdan.notification.messaging.IncomingEvents.SubscriptionCharged;
import com.cuzdan.notification.messaging.IncomingEvents.SubscriptionReminder;
import com.cuzdan.notification.messaging.IncomingEvents.UserDeactivated;
import com.cuzdan.notification.messaging.IncomingEvents.UserRegistered;
import com.cuzdan.notification.service.NotificationDispatcher;
import com.cuzdan.notification.service.NotificationTemplates;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.amqp.support.converter.SmartMessageConverter;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.ResolvableType;
import org.springframework.stereotype.Component;

import static com.cuzdan.notification.messaging.IncomingEvents.*;

/**
 * {@code notification.queue} tüketicisi (6.6). Kuyrukta 19 olay tipi var; mesajın {@code type} başlığına
 * (= eventType) göre tablodan gövdenin açılacağı kopya ve yapılacak iş bulunur. Her olay
 * {@link IdempotentEventProcessor} içinde işlenir: aynı eventId ikinci kez gelirse bildirim tekrar üretilmez, iş hata
 * verirse hiçbir şey kalmaz ve mesaj yeniden denenir (3 deneme sonra notification.dlq).
 * <p>
 * {@code admin.announcement.created} (6.7) ayrı yoldan işlenir: alıcılar olayda yok, S5 ile auth-service'ten alınır.
 * Bu HTTP çağrısı idempotent işlemin <b>dışında</b> yapılır: 2 sn'ye kadar sürebilen bir çağrı boyunca veritabanı
 * bağlantısı ve işlem açık tutulmaz. Bedeli: aynı duyuru ikinci kez gelirse auth-service bir kez fazladan sorulur,
 * ama bildirimler yine bir kez üretilir. auth-service yanıt vermezse istisna mesajı yeniden denetir, sonra DLQ.
 */
@Slf4j
@Component
public class NotificationEventListener {

    private static final ParameterizedTypeReference<EventEnvelope<Map<String, Object>>> ANY =
            new ParameterizedTypeReference<>() { };

    private static final ParameterizedTypeReference<EventEnvelope<AnnouncementCreated>> ANNOUNCEMENT =
            new ParameterizedTypeReference<>() { };

    private final IdempotentEventProcessor idempotent;
    private final MessageConverter messageConverter;
    private final NotificationTemplates templates;
    private final NotificationDispatcher dispatcher;
    private final AuthUserClient authUserClient;
    private final Map<String, Handler<?>> handlers = new HashMap<>();

    public NotificationEventListener(IdempotentEventProcessor idempotent, MessageConverter messageConverter,
                                     NotificationTemplates templates, NotificationDispatcher dispatcher,
                                     AuthUserClient authUserClient, MailProperties mailProperties) {
        this.idempotent = idempotent;
        this.messageConverter = messageConverter;
        this.templates = templates;
        this.dispatcher = dispatcher;
        this.authUserClient = authUserClient;

        on(USER_REGISTERED, UserRegistered.class, e -> dispatcher.userRegistered(e.userId(), templates.welcome(e)));
        on(USER_DEACTIVATED, UserDeactivated.class, e -> dispatcher.userDeactivated(e.userId()));

        on(MEMBER_INVITED, MemberInvited.class, e -> {
            dispatcher.deliver(templates.invited(e));
            dispatcher.email(templates.invitationEmail(e, mailProperties.appUrl()));
        });
        on(MEMBER_JOINED, MemberJoined.class, e -> dispatcher.deliver(templates.joined(e)));
        on(MEMBER_LEFT, MemberLeft.class, e -> dispatcher.deliver(templates.left(e)));
        on(EXPENSE_CREATED, ExpenseChanged.class, e -> dispatcher.deliver(templates.expenseCreated(e)));
        on(EXPENSE_UPDATED, ExpenseChanged.class, e -> dispatcher.deliver(templates.expenseUpdated(e)));
        on(EXPENSE_DELETED, ExpenseDeleted.class, e -> dispatcher.deliver(templates.expenseDeleted(e)));
        on(SETTLEMENT_CREATED, SettlementCreated.class, e -> dispatcher.deliver(templates.settlementCreated(e)));
        on(SETTLEMENT_CONFIRMED, SettlementResponded.class,
                e -> dispatcher.deliver(templates.settlementResponded(e)));
        on(SETTLEMENT_REJECTED, SettlementResponded.class,
                e -> dispatcher.deliver(templates.settlementResponded(e)));
        on(DEBT_REMINDER, DebtReminder.class, e -> dispatcher.deliver(templates.debtReminder(e)));

        on(BUDGET_THRESHOLD, BudgetThreshold.class, e -> dispatcher.deliver(templates.budgetThreshold(e)));
        on(SUBSCRIPTION_CHARGED, SubscriptionCharged.class,
                e -> dispatcher.deliver(templates.subscriptionCharged(e)));
        on(SUBSCRIPTION_REMINDER, SubscriptionReminder.class,
                e -> dispatcher.deliver(templates.subscriptionReminder(e)));
        on(BILL_DUE, BillDue.class, e -> dispatcher.deliver(templates.billDue(e)));
        on(BILL_OVERDUE, BillOverdue.class, e -> dispatcher.deliver(templates.billOverdue(e)));
        on(MONTHLY_SUMMARY, MonthlySummary.class, e -> dispatcher.deliver(templates.monthlySummary(e)));
    }

    @RabbitListener(queues = ConsumerQueue.Names.NOTIFICATION)
    public void onMessage(Message message) {
        String type = eventType(message);
        Handler<?> handler = handlers.get(type);
        if (handler != null) {
            handle(message, handler);
        } else if (ANNOUNCEMENT_CREATED.equals(type)) {
            distributeAnnouncement(message);
        } else {
            log.warn("Beklenmeyen olay tipi atlandı: {} messageId={}", type,
                    message.getMessageProperties().getMessageId());
        }
    }

    /** A4: aktif kullanıcılar (S5) → herkese SYSTEM bildirimi, toplu INSERT. */
    private void distributeAnnouncement(Message message) {
        EventEnvelope<AnnouncementCreated> envelope = convert(message, ANNOUNCEMENT);
        AnnouncementCreated event = envelope.payload();
        List<Long> activeIds = Objects.requireNonNullElse(authUserClient.findActiveIds(), List.of());
        idempotent.process(envelope, () -> {
            int count = dispatcher.broadcast(templates.announcement(event), activeIds);
            log.info("Duyuru dağıtıldı: announcementId={} alıcı={}/{}", event.announcementId(), count,
                    activeIds.size());
        });
    }

    private <T> void handle(Message message, Handler<T> handler) {
        EventEnvelope<T> envelope = convert(message, handler.envelopeType());
        idempotent.process(envelope, () -> handler.action().accept(envelope.payload()));
    }

    private <T> void on(String eventType, Class<T> payloadType, Consumer<T> action) {
        handlers.put(eventType, new Handler<>(ParameterizedTypeReference.forType(
                ResolvableType.forClassWithGenerics(EventEnvelope.class, payloadType).getType()), action));
    }

    /** Başlık yoksa (elle gönderilmiş mesaj) zarfın kendisinden okunur. */
    private String eventType(Message message) {
        String type = message.getMessageProperties().getType();
        return type != null ? type : String.valueOf(convert(message, ANY).eventType());
    }

    @SuppressWarnings("unchecked")
    private <T> T convert(Message message, ParameterizedTypeReference<T> type) {
        return (T) ((SmartMessageConverter) messageConverter).fromMessage(message, type);
    }

    /** Bir olay tipinin zarf türü ({@code EventEnvelope<Payload>}) ve işi. */
    private record Handler<T>(ParameterizedTypeReference<EventEnvelope<T>> envelopeType, Consumer<T> action) {
    }
}
