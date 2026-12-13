package com.cuzdan.common.messaging;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml (hepsi isteğe bağlı):
 * <pre>
 * cuzdan:
 *   messaging:
 *     publish-enabled: true          # false: olaylar RabbitMQ'ya gönderilmez (ör. bazı testlerde)
 *     exchange: cuzdan.events
 *     producer: group-service        # boşsa spring.application.name
 * </pre>
 */
@ConfigurationProperties(prefix = "cuzdan.messaging")
public class MessagingProperties {

    private boolean publishEnabled = true;
    private String exchange = MessagingConstants.EVENTS_EXCHANGE;
    private String producer;

    public boolean isPublishEnabled() {
        return publishEnabled;
    }

    public void setPublishEnabled(boolean publishEnabled) {
        this.publishEnabled = publishEnabled;
    }

    public String getExchange() {
        return exchange;
    }

    public void setExchange(String exchange) {
        this.exchange = exchange;
    }

    public String getProducer() {
        return producer;
    }

    public void setProducer(String producer) {
        this.producer = producer;
    }
}
