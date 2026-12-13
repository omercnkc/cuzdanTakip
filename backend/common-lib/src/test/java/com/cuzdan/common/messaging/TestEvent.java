package com.cuzdan.common.messaging;

public record TestEvent(Long id, String note) implements IntegrationEvent {

    public static final String EVENT_TYPE = "test.happened";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
}
