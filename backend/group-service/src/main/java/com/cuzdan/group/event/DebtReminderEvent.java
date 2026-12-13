package com.cuzdan.group.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import java.math.BigDecimal;
import java.util.List;

/**
 * Haftalık borç hatırlatması (plan §5.2 A12, routing key: group.debt.reminder). Kullanıcı başına tek olay; borçlu
 * olduğu her grup bir satır: "Ev grubunda 100,00 TL, Tatil grubunda 50,00 TL borcun var". Tercihi kapalıysa
 * notification-service atlar (plan §12).
 * <p>
 * Toplam tutar bilerek yok: her grubun kendi para birimi var, farklı birimler toplanamaz.
 *
 * @param groups en büyük borç önce; boş olmaz
 */
public record DebtReminderEvent(Long userId, List<GroupDebt> groups) implements IntegrationEvent {

    public static final String EVENT_TYPE = "group.debt.reminder";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }

    /** @param amount onay bekleyen ödemeler düşüldükten sonra kalan borç (pozitif, 2 ondalık) */
    public record GroupDebt(Long groupId, String groupName, BigDecimal amount, String currency) {
    }
}
