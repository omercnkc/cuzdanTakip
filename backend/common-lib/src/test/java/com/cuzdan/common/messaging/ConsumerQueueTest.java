package com.cuzdan.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;

class ConsumerQueueTest {

    @Test
    void namesFollowPlan() {
        assertThat(ConsumerQueue.BUDGET_GROUP_EXPENSE.queueName()).isEqualTo("budget.group-expense.queue");
        assertThat(ConsumerQueue.BUDGET_GROUP_EXPENSE.deadLetterQueueName()).isEqualTo("budget.group-expense.dlq");
        assertThat(ConsumerQueue.GROUP_USER_EVENTS.deadLetterQueueName()).isEqualTo("group.user-events.dlq");
        assertThat(ConsumerQueue.NOTIFICATION.deadLetterQueueName()).isEqualTo("notification.dlq");
    }

    @Test
    void queueIsDurableAndDeadLettersToDlxByQueueName() {
        List<Queue> queues = ConsumerQueue.GROUP_USER_EVENTS.declarables().getDeclarablesByType(Queue.class);
        Queue main = queues.stream().filter(q -> q.getName().equals("group.user-events.queue")).findFirst()
                .orElseThrow();
        Queue dlq = queues.stream().filter(q -> q.getName().equals("group.user-events.dlq")).findFirst()
                .orElseThrow();

        assertThat(main.isDurable()).isTrue();
        assertThat(main.getArguments())
                .containsEntry("x-dead-letter-exchange", "cuzdan.dlx")
                .containsEntry("x-dead-letter-routing-key", "group.user-events.queue");
        assertThat(dlq.isDurable()).isTrue();
        assertThat(dlq.getArguments()).doesNotContainKey("x-dead-letter-exchange");
    }

    @Test
    void bindingsCoverEveryRoutingKeyPlusDlq() {
        List<Binding> bindings = ConsumerQueue.GROUP_USER_EVENTS.declarables().getDeclarablesByType(Binding.class);

        assertThat(bindings).extracting(Binding::getExchange, Binding::getRoutingKey, Binding::getDestination)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("cuzdan.events", "user.updated", "group.user-events.queue"),
                        org.assertj.core.groups.Tuple.tuple("cuzdan.events", "user.deactivated",
                                "group.user-events.queue"),
                        org.assertj.core.groups.Tuple.tuple("cuzdan.dlx", "group.user-events.queue",
                                "group.user-events.dlq"));
    }
}
