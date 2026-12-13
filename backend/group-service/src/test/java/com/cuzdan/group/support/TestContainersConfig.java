package com.cuzdan.group.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/**
 * Entegrasyon testlerinin altyapısı: üretimle aynı MySQL sürümü (docker-compose: mysql:8.4).
 * {@code @ServiceConnection} konteynerin adresini ve şifresini datasource ayarlarının yerine koyar. Spring test
 * context'i önbelleklendiği için konteyner tüm entegrasyon test sınıfları için bir kez başlar.
 * Redis: auth-service kullanıcı bilgisi cache'i (5.4).
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestContainersConfig {

    @Bean
    @ServiceConnection
    MySQLContainer mysql() {
        return new MySQLContainer("mysql:8.4").withDatabaseName("group_db");
    }

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redis() {
        return new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    }

    /** Faz 6: olaylar commit sonrası buraya yayınlanır; testler {@link RabbitEventProbe} ile yakalar. */
    @Bean
    @ServiceConnection
    RabbitMQContainer rabbit() {
        return new RabbitMQContainer("rabbitmq:3-management");
    }
}
