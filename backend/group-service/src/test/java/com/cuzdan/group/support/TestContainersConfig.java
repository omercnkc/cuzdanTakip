package com.cuzdan.group.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mysql.MySQLContainer;

/**
 * Entegrasyon testlerinin altyapısı: üretimle aynı MySQL sürümü (docker-compose: mysql:8.4).
 * {@code @ServiceConnection} konteynerin adresini ve şifresini datasource ayarlarının yerine koyar. Spring test
 * context'i önbelleklendiği için konteyner tüm entegrasyon test sınıfları için bir kez başlar.
 * Redis, bakiye önbelleği (5.9) gelince eklenecek.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestContainersConfig {

    @Bean
    @ServiceConnection
    MySQLContainer mysql() {
        return new MySQLContainer("mysql:8.4").withDatabaseName("group_db");
    }
}
