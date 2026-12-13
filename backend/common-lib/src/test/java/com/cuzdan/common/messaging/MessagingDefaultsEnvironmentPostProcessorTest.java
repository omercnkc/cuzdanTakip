package com.cuzdan.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

class MessagingDefaultsEnvironmentPostProcessorTest {

    private final MessagingDefaultsEnvironmentPostProcessor processor = new MessagingDefaultsEnvironmentPostProcessor();

    @Test
    void addsReliabilityDefaults() {
        StandardEnvironment env = new StandardEnvironment();
        processor.postProcessEnvironment(env, null);

        assertThat(env.getProperty("spring.rabbitmq.publisher-confirm-type")).isEqualTo("correlated");
        assertThat(env.getProperty("spring.rabbitmq.publisher-returns")).isEqualTo("true");
        assertThat(env.getProperty("spring.rabbitmq.template.mandatory")).isEqualTo("true");
        assertThat(env.getProperty("spring.rabbitmq.listener.simple.retry.enabled")).isEqualTo("true");
        // max-retries=2 → ilk deneme + 2 tekrar = toplam 3 deneme
        assertThat(env.getProperty("spring.rabbitmq.listener.simple.retry.max-retries")).isEqualTo("2");
        assertThat(env.getProperty("spring.rabbitmq.listener.simple.retry.multiplier")).isEqualTo("2.0");
        assertThat(env.getProperty("spring.rabbitmq.listener.simple.default-requeue-rejected")).isEqualTo("false");
    }

    @Test
    void serviceConfigurationWinsOverDefaults() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("application.yml",
                Map.of("spring.rabbitmq.listener.simple.retry.max-retries", "5")));
        processor.postProcessEnvironment(env, null);

        assertThat(env.getProperty("spring.rabbitmq.listener.simple.retry.max-retries")).isEqualTo("5");
    }

    @Test
    void connectionComesFromEnvFileVariablesOrLocalDefaults() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource(".env",
                Map.of("RABBITMQ_USER", "cuzdan", "RABBITMQ_HOST", "rabbitmq")));
        processor.postProcessEnvironment(env, null);

        assertThat(env.getProperty("spring.rabbitmq.username")).isEqualTo("cuzdan");
        assertThat(env.getProperty("spring.rabbitmq.host")).isEqualTo("rabbitmq");
        assertThat(env.getProperty("spring.rabbitmq.port")).isEqualTo("5672");
    }

    @Test
    void isIdempotent() {
        StandardEnvironment env = new StandardEnvironment();
        processor.postProcessEnvironment(env, null);
        int count = env.getPropertySources().size();
        processor.postProcessEnvironment(env, null);
        assertThat(env.getPropertySources().size()).isEqualTo(count);
    }
}
