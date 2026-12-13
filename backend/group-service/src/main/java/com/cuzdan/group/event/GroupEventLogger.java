package com.cuzdan.group.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Faz 6'ya kadar olayların gerçekten ve yalnızca commit sonrası yayınlandığını log'da görmek için (budget-service
 * ile aynı yaklaşım). AFTER_COMMIT varsayılan fazdır: işlem geri alınırsa olay da gitmez. Faz 6'daki RabbitMQ
 * adaptörü aynı mekanizmayla dinleyecek.
 */
@Slf4j
@Component
public class GroupEventLogger {

    @TransactionalEventListener
    public void onInvited(GroupMemberInvitedEvent event) {
        log.info("Olay yayınlandı: {} invitationId={} groupId={} inviterId={} inviteeUserId={}",
                GroupMemberInvitedEvent.EVENT_TYPE, event.invitationId(), event.groupId(), event.inviterId(),
                event.inviteeUserId());
    }

    @TransactionalEventListener
    public void onLeft(GroupMemberLeftEvent event) {
        log.info("Olay yayınlandı: {} groupId={} userId={} reason={} removedBy={}",
                GroupMemberLeftEvent.EVENT_TYPE, event.groupId(), event.userId(), event.reason(), event.removedBy());
    }

    @TransactionalEventListener
    public void onJoined(GroupMemberJoinedEvent event) {
        log.info("Olay yayınlandı: {} groupId={} userId={} via={}",
                GroupMemberJoinedEvent.EVENT_TYPE, event.groupId(), event.userId(), event.via());
    }

    @TransactionalEventListener
    public void onExpenseCreated(GroupExpenseCreatedEvent event) {
        log.info("Olay yayınlandı: {} expenseId={} groupId={} actorId={} amount={} shares={}",
                GroupExpenseCreatedEvent.EVENT_TYPE, event.expenseId(), event.groupId(), event.actorId(),
                event.amount(), event.shares().size());
    }

    @TransactionalEventListener
    public void onExpenseUpdated(GroupExpenseUpdatedEvent event) {
        log.info("Olay yayınlandı: {} expenseId={} version={} groupId={} actorId={} amount={} shares={}",
                GroupExpenseUpdatedEvent.EVENT_TYPE, event.expenseId(), event.version(), event.groupId(),
                event.actorId(), event.amount(), event.shares().size());
    }

    @TransactionalEventListener
    public void onExpenseDeleted(GroupExpenseDeletedEvent event) {
        log.info("Olay yayınlandı: {} expenseId={} groupId={} actorId={}",
                GroupExpenseDeletedEvent.EVENT_TYPE, event.expenseId(), event.groupId(), event.actorId());
    }

    @TransactionalEventListener
    public void onSettlementCreated(GroupSettlementCreatedEvent event) {
        log.info("Olay yayınlandı: {} settlementId={} groupId={} from={} to={} amount={}",
                GroupSettlementCreatedEvent.EVENT_TYPE, event.settlementId(), event.groupId(), event.fromUserId(),
                event.toUserId(), event.amount());
    }

    @TransactionalEventListener
    public void onDebtReminder(DebtReminderEvent event) {
        log.info("Olay yayınlandı: {} userId={} groups={}", DebtReminderEvent.EVENT_TYPE, event.userId(),
                event.groups().stream().map(g -> g.groupId() + ":" + g.amount()).toList());
    }

    @TransactionalEventListener
    public void onSettlementResponded(GroupSettlementRespondedEvent event) {
        log.info("Olay yayınlandı: {} settlementId={} groupId={} from={} to={} amount={}", event.eventType(),
                event.settlementId(), event.groupId(), event.fromUserId(), event.toUserId(), event.amount());
    }
}
