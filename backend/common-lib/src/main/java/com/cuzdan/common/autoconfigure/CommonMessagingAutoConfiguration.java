package com.cuzdan.common.autoconfigure;

import com.cuzdan.common.messaging.IdempotentEventProcessor;
import com.cuzdan.common.messaging.InferredTypeOnlyJavaTypeMapper;
import com.cuzdan.common.messaging.IntegrationEventRelay;
import com.cuzdan.common.messaging.ListenerCorrelationPostProcessor;
import com.cuzdan.common.messaging.MessagingProperties;
import com.cuzdan.common.messaging.MessagingTopology;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.JacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;

/**
 * RabbitMQ kullanan servislerde (spring-boot-starter-rabbitmq pom'da ise) olay yayınlama ve tüketme altyapısı:
 * ortak exchange'ler, JSON converter, yönlenemeyen mesaj log'u, commit sonrası yayın adaptörü, tüketicide
 * correlation id ve idempotent tüketici yardımcısı. Bağlantı, publisher confirms ve retry varsayılanları
 * {@link com.cuzdan.common.messaging.MessagingDefaultsEnvironmentPostProcessor}'dan gelir.
 * AMQP bağımlılığı olmayan servislerde (gateway, discovery) hiçbiri devreye girmez.
 */
@AutoConfiguration(afterName = {
        "org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration",
        "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
        "org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration"})
@ConditionalOnClass(name = "org.springframework.amqp.rabbit.core.RabbitTemplate")
@EnableConfigurationProperties(MessagingProperties.class)
public class CommonMessagingAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(CommonMessagingAutoConfiguration.class);

    /** cuzdan.events (topic) ve cuzdan.dlx (direct); RabbitAdmin bağlantı kurulunca broker'da oluşturur. */
    @Bean
    public Declarables cuzdanExchanges() {
        return MessagingTopology.exchanges();
    }

    /**
     * Mesaj gövdesi JSON. Boot RabbitTemplate'e ve listener factory'ye bu bean'i takar. Tüketici, gövdeyi
     * üreticinin sınıf adına (__TypeId__ başlığı) göre değil, dinleyici metodunun parametre tipine göre açar
     * ({@link InferredTypeOnlyJavaTypeMapper}): servisler birbirinin sınıflarını bilmez, her biri olayın kendi
     * kopyasını tutar.
     */
    @Bean
    @ConditionalOnMissingBean(MessageConverter.class)
    public MessageConverter cuzdanJsonMessageConverter(ObjectProvider<JsonMapper> jsonMapper) {
        JsonMapper mapper = jsonMapper.getIfAvailable();
        JacksonJsonMessageConverter converter = mapper != null
                ? new JacksonJsonMessageConverter(mapper) : new JacksonJsonMessageConverter();
        InferredTypeOnlyJavaTypeMapper typeMapper = new InferredTypeOnlyJavaTypeMapper();
        typeMapper.setTypePrecedence(JacksonJavaTypeMapper.TypePrecedence.INFERRED);
        converter.setJavaTypeMapper(typeMapper);
        converter.setAlwaysConvertToInferredType(true);
        return converter;
    }

    /** mandatory=true iken hiçbir kuyruğa bağlanmamış routing key ile gönderilen mesaj buraya döner. */
    @Bean
    public RabbitTemplateCustomizer cuzdanReturnsLogger() {
        return template -> template.setReturnsCallback(returned -> log.warn(
                "Mesaj hiçbir kuyruğa yönlenemedi: exchange={} routingKey={} sebep={} eventId={}",
                returned.getExchange(), returned.getRoutingKey(), returned.getReplyText(),
                returned.getMessage().getMessageProperties().getMessageId()));
    }

    /** BeanPostProcessor olduğu için static: diğer bean'lerden önce, erken oluşturulur. */
    @Bean
    public static ListenerCorrelationPostProcessor listenerCorrelationPostProcessor() {
        return new ListenerCorrelationPostProcessor();
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnSingleCandidate(RabbitTemplate.class)
    @ConditionalOnProperty(prefix = "cuzdan.messaging", name = "publish-enabled", matchIfMissing = true)
    public IntegrationEventRelay integrationEventRelay(RabbitTemplate rabbitTemplate, MessagingProperties properties,
                                                       Environment environment) {
        String producer = StringUtils.hasText(properties.getProducer())
                ? properties.getProducer()
                : environment.getProperty("spring.application.name", "unknown-service");
        return new IntegrationEventRelay(rabbitTemplate, properties.getExchange(), producer);
    }

    /** processed_events tablosu servisin kendi veritabanında olduğu için yalnızca veritabanı olan serviste. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.jdbc.core.JdbcTemplate")
    @ConditionalOnBean(DataSource.class)
    @ConditionalOnSingleCandidate(PlatformTransactionManager.class)
    static class IdempotencyConfiguration {

        @Bean
        @ConditionalOnMissingBean
        IdempotentEventProcessor idempotentEventProcessor(DataSource dataSource,
                                                          PlatformTransactionManager transactionManager) {
            return new IdempotentEventProcessor(new JdbcTemplate(dataSource),
                    new TransactionTemplate(transactionManager));
        }
    }
}
