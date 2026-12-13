package com.cuzdan.group.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import java.math.BigDecimal;

/**
 * Alacaklı ödemeyi onayladı ya da reddetti (plan §5.2 A11, routing key: group.settlement.confirmed /
 * group.settlement.rejected). notification-service borçluya sonucu bildirir. İki olay aynı alanları taşıdığı için
 * tek record; routing key {@link #eventType()} ile seçilir.
 *
 * @param confirmed true: onaylandı (bakiyeye girdi), false: reddedildi
 */
public record GroupSettlementRespondedEvent(Long settlementId, Long groupId, String groupName, Long fromUserId,
                                            Long toUserId, String toName, BigDecimal amount, boolean confirmed)
        implements IntegrationEvent {

    public static final String CONFIRMED = "group.settlement.confirmed";
    public static final String REJECTED = "group.settlement.rejected";

    @Override
    public String eventType() {
        return confirmed ? CONFIRMED : REJECTED;
    }
}
