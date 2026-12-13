package com.cuzdan.budget.config;

import com.cuzdan.common.messaging.ConsumerQueue;
import org.springframework.amqp.core.Declarables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * budget-service'in dinlediği kuyruk (plan §11.1): {@code budget.group-expense.queue} ← {@code group.expense.*},
 * DLQ'su {@code budget.group-expense.dlq}. RabbitAdmin bağlantı kurulunca broker'da oluşturur.
 */
@Configuration(proxyBeanMethods = false)
public class MessagingConfig {

    @Bean
    Declarables budgetGroupExpenseQueue() {
        return ConsumerQueue.BUDGET_GROUP_EXPENSE.declarables();
    }
}
