package com.cuzdan.common.messaging;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.ClassUtils;

/**
 * RabbitMQ kullanan her serviste aynı olması gereken ayarları EN DÜŞÜK öncelikle ekler (plan §11.3, görev 6.2).
 * Servis application.yml'da aynı anahtarı yazarsa onunki geçerli olur.
 *
 * <ul>
 *   <li><b>Bağlantı:</b> {@code RABBITMQ_HOST/PORT/USER/PASSWORD} (.env), yoksa localhost:5672.</li>
 *   <li><b>Publisher confirms + returns:</b> broker mesajı aldığını onaylar; hiçbir kuyruğa yönlenemeyen
 *       mesaj (mandatory) üreticiye geri döner ve log'lanır.</li>
 *   <li><b>Retry:</b> tüketici hata verirse toplam 3 deneme (ilk + 2 tekrar), aralar 1 sn → 2 sn (üstel).
 *       Tükenince mesaj yeniden kuyruğa konmaz, reddedilir → DLX → DLQ.</li>
 * </ul>
 */
public class MessagingDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor {

    static final String PROPERTY_SOURCE_NAME = "cuzdanMessagingDefaults";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!ClassUtils.isPresent("org.springframework.amqp.rabbit.core.RabbitTemplate", getClass().getClassLoader())
                || environment.getPropertySources().contains(PROPERTY_SOURCE_NAME)) {
            return;
        }
        environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, defaults()));
    }

    static Map<String, Object> defaults() {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("spring.rabbitmq.host", "${RABBITMQ_HOST:localhost}");
        d.put("spring.rabbitmq.port", "${RABBITMQ_PORT:5672}");
        d.put("spring.rabbitmq.username", "${RABBITMQ_USER:guest}");
        d.put("spring.rabbitmq.password", "${RABBITMQ_PASSWORD:guest}");

        d.put("spring.rabbitmq.publisher-confirm-type", "correlated");
        d.put("spring.rabbitmq.publisher-returns", "true");
        d.put("spring.rabbitmq.template.mandatory", "true");

        d.put("spring.rabbitmq.listener.simple.retry.enabled", "true");
        d.put("spring.rabbitmq.listener.simple.retry.max-retries", "2");
        d.put("spring.rabbitmq.listener.simple.retry.initial-interval", "1s");
        d.put("spring.rabbitmq.listener.simple.retry.multiplier", "2.0");
        d.put("spring.rabbitmq.listener.simple.retry.max-interval", "10s");
        d.put("spring.rabbitmq.listener.simple.default-requeue-rejected", "false");
        return d;
    }
}
