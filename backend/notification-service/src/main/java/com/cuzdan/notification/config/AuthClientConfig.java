package com.cuzdan.notification.config;

import com.cuzdan.notification.client.AuthUserClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Configuration;

/** auth-service Feign istemcisini açar (S5). */
@Configuration(proxyBeanMethods = false)
@EnableFeignClients(clients = AuthUserClient.class)
public class AuthClientConfig {
}
