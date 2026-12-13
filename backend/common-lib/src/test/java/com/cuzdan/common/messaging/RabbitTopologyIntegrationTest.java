package com.cuzdan.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 6.2 topolojisi gerçek RabbitMQ'da: kuyruklar/bağlamalar plan §11.1'deki gibi mi, tüketici hata verince
 * 3 deneme + üstel bekleme sonrası mesaj DLQ'ya düşüyor mu, yönlenemeyen mesaj log'lanıyor mu.
 */
@ExtendWith(OutputCaptureExtension.class)
class RabbitTopologyIntegrationTest extends RabbitTestSupport {

    /** Koddaki tüm olay tipleri (6.3'te üreticiler bunları yayınlayacak). */
    private static final List<String> ALL_EVENT_TYPES = List.of(
            "user.registered", "user.updated", "user.deactivated", "admin.announcement.created",
            "group.member.invited", "group.member.joined", "group.member.left",
            "group.expense.created", "group.expense.updated", "group.expense.deleted",
            "group.settlement.created", "group.settlement.confirmed", "group.settlement.rejected",
            "group.debt.reminder", "budget.threshold.exceeded", "subscription.charged", "subscription.reminder",
            "bill.due.reminder", "bill.overdue", "monthly.summary.ready");

    record NamedEvent(String type) implements IntegrationEvent {
        @Override
        public String eventType() {
            return type;
        }
    }

    @Test
    void everyEventTypeReachesExactlyThePlannedQueues() {
        serviceLikeRunner().withUserConfiguration(AllQueues.class).run(context -> {
            RabbitAdmin admin = context.getBean(RabbitAdmin.class);
            admin.initialize();
            purgeAll(admin);
            IntegrationEventRelay relay = context.getBean(IntegrationEventRelay.class);

            ALL_EVENT_TYPES.forEach(type -> relay.publish(new NamedEvent(type)));

            // budget: group.expense.* (3) · group: user.updated + user.deactivated (2) · notification: user.updated hariç hepsi
            Map<ConsumerQueue, Integer> expected = Map.of(
                    ConsumerQueue.BUDGET_GROUP_EXPENSE, 3,
                    ConsumerQueue.GROUP_USER_EVENTS, 2,
                    ConsumerQueue.NOTIFICATION, ALL_EVENT_TYPES.size() - 1);
            awaitTrue(() -> expected.entrySet().stream()
                    .allMatch(e -> messageCount(admin, e.getKey().queueName()) == e.getValue()));
            for (ConsumerQueue queue : ConsumerQueue.values()) {
                QueueInformation info = admin.getQueueInfo(queue.queueName());
                assertThat((int) info.getMessageCount()).as(queue.queueName()).isEqualTo(expected.get(queue));
                assertThat(messageCount(admin, queue.deadLetterQueueName())).isZero();
            }
            purgeAll(admin);
        });
    }

    @Test
    void failingConsumerIsTriedThreeTimesWithBackoffThenMessageGoesToDlq() {
        serviceLikeRunner().withUserConfiguration(FailingBudgetConsumer.class).run(context -> {
            RabbitAdmin admin = context.getBean(RabbitAdmin.class);
            purgeAll(admin);
            FailingListener listener = context.getBean(FailingListener.class);

            context.getBean(IntegrationEventRelay.class).publish(new NamedEvent("group.expense.created"));

            String dlq = ConsumerQueue.BUDGET_GROUP_EXPENSE.deadLetterQueueName();
            awaitTrue(() -> messageCount(admin, dlq) == 1);
            List<Long> at = listener.attemptsAt;
            assertThat(at).hasSize(3);
            // Üstel bekleme: ~1 sn, sonra ~2 sn (biraz tolerans)
            assertThat(at.get(1) - at.get(0)).isBetween(900L, 1900L);
            assertThat(at.get(2) - at.get(1)).isBetween(1800L, 3500L);
            assertThat(messageCount(admin, ConsumerQueue.BUDGET_GROUP_EXPENSE.queueName())).isZero();
            purgeAll(admin);
        });
    }

    @Test
    void unroutableEventIsReturnedAndLogged(CapturedOutput output) {
        serviceLikeRunner().run(context -> {
            context.getBean(IntegrationEventRelay.class).publish(new NamedEvent("nobody.listens.here"));
            awaitTrue(() -> output.getOut().contains("Mesaj hiçbir kuyruğa yönlenemedi"));
            assertThat(output.getOut()).contains("routingKey=nobody.listens.here")
                    .doesNotContain("onaylanmadı");
        });
    }

    private static int messageCount(RabbitAdmin admin, String queue) {
        QueueInformation info = admin.getQueueInfo(queue);
        return info == null ? -1 : (int) info.getMessageCount();
    }

    private static void purgeAll(RabbitAdmin admin) {
        for (ConsumerQueue queue : ConsumerQueue.values()) {
            if (admin.getQueueInfo(queue.queueName()) != null) {
                admin.purgeQueue(queue.queueName(), false);
                admin.purgeQueue(queue.deadLetterQueueName(), false);
            }
        }
    }


    @Configuration(proxyBeanMethods = false)
    static class AllQueues {

        @Bean
        Declarables budgetQueue() {
            return ConsumerQueue.BUDGET_GROUP_EXPENSE.declarables();
        }

        @Bean
        Declarables groupQueue() {
            return ConsumerQueue.GROUP_USER_EVENTS.declarables();
        }

        @Bean
        Declarables notificationQueue() {
            return ConsumerQueue.NOTIFICATION.declarables();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class FailingBudgetConsumer {

        @Bean
        Declarables budgetQueue() {
            return ConsumerQueue.BUDGET_GROUP_EXPENSE.declarables();
        }

        @Bean
        FailingListener failingListener() {
            return new FailingListener();
        }
    }

    static class FailingListener {

        final List<Long> attemptsAt = new CopyOnWriteArrayList<>();

        @RabbitListener(queues = "budget.group-expense.queue")
        public void on(com.cuzdan.common.event.EventEnvelope<Map<String, Object>> envelope) {
            attemptsAt.add(System.currentTimeMillis());
            throw new IllegalStateException("bilerek hata: " + envelope.eventType());
        }
    }
}
