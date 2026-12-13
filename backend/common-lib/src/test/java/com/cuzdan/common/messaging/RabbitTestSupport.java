package com.cuzdan.common.messaging;

import com.cuzdan.common.autoconfigure.CommonMessagingAutoConfiguration;
import java.time.Duration;
import java.util.function.BooleanSupplier;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

/** Gerçek RabbitMQ testleri için tek container (sınıflar arasında paylaşılır, Ryuk JVM bitince kaldırır). */
abstract class RabbitTestSupport {

    static final RabbitMQContainer RABBIT = new RabbitMQContainer(DockerImageName.parse("rabbitmq:3-management"));

    static {
        RABBIT.start();
    }

    /** Servisteki gibi: ortak varsayılanlar (confirms, returns, retry) + broker adresi. */
    static ApplicationContextRunner serviceLikeRunner() {
        return new ApplicationContextRunner()
                .withInitializer(context -> new MessagingDefaultsEnvironmentPostProcessor()
                        .postProcessEnvironment(context.getEnvironment(), null))
                .withConfiguration(AutoConfigurations.of(RabbitAutoConfiguration.class,
                        DataSourceAutoConfiguration.class, DataSourceTransactionManagerAutoConfiguration.class,
                        TransactionAutoConfiguration.class, CommonMessagingAutoConfiguration.class))
                .withPropertyValues("spring.application.name=group-service",
                        "spring.datasource.generate-unique-name=true",
                        "spring.rabbitmq.host=" + RABBIT.getHost(),
                        "spring.rabbitmq.port=" + RABBIT.getAmqpPort(),
                        "spring.rabbitmq.username=" + RABBIT.getAdminUsername(),
                        "spring.rabbitmq.password=" + RABBIT.getAdminPassword());
    }

    static void awaitTrue(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("20 sn içinde beklenen duruma ulaşılmadı");
            }
            Thread.sleep(50);
        }
    }
}
