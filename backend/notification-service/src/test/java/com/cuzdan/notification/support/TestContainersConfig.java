package com.cuzdan.notification.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/**
 * Entegrasyon testlerinin altyapısı: üretimle aynı MySQL 8.4 ve RabbitMQ 3. {@code @ServiceConnection} adres ve
 * şifreleri ayarların yerine koyar; test context'i önbelleklendiği için konteynerler bir kez başlar.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestContainersConfig {

    @Bean
    @ServiceConnection
    MySQLContainer mysql() {
        return new MySQLContainer("mysql:8.4").withDatabaseName("notification_db");
    }

    /** Okunmamış sayısı cache'i (6.8). Redis'in hazır Testcontainers modülü yok: genel konteyner + ad ile bağlantı. */
    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redis() {
        return new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    }

    @Bean
    @ServiceConnection
    RabbitMQContainer rabbit() {
        return new RabbitMQContainer("rabbitmq:3-management");
    }
}
