package com.cuzdan.group.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import java.math.BigDecimal;

/**
 * Borçlu ödeme bildirdi (plan §5.2 A10, routing key: group.settlement.created). notification-service alacaklıya
 * "X sana Y TL ödediğini bildirdi, onayla" bildirimi üretir.
 */
public record GroupSettlementCreatedEvent(Long settlementId, Long groupId, String groupName, Long fromUserId,
                                          String fromName, Long toUserId, BigDecimal amount, String note)
        implements IntegrationEvent {

    public static final String EVENT_TYPE = "group.settlement.created";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
}
