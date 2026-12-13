package com.cuzdan.budget.messaging;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * group-service'in harcama olaylarının budget-service'teki kopyaları (6.4). Yalnızca yansıtma için gereken alanlar
 * var; olaydaki diğer alanlar (actorName, category...) JSON okunurken yok sayılır. Servisler birbirinin sınıflarını
 * paylaşmaz: üretici alan eklese de bu kopya bozulmaz.
 */
public final class GroupExpenseMessages {

    public static final String CREATED = "group.expense.created";
    public static final String UPDATED = "group.expense.updated";
    public static final String DELETED = "group.expense.deleted";

    private GroupExpenseMessages() {
    }

    public record Share(Long userId, BigDecimal amount) {
    }

    /** İlk hal: harcamanın @Version'ı henüz 0. */
    public record Created(Long expenseId, Long groupId, String groupName, String description, LocalDate expenseDate,
                          List<Share> shares) {

        public GroupExpenseSnapshot snapshot() {
            return new GroupExpenseSnapshot(expenseId, 0L, groupName, description, expenseDate, shares);
        }
    }

    /** Güncel halin tamamı; {@code version} commit'te yazılan @Version. */
    public record Updated(Long expenseId, long version, Long groupId, String groupName, String description,
                          LocalDate expenseDate, List<Share> shares) {

        public GroupExpenseSnapshot snapshot() {
            return new GroupExpenseSnapshot(expenseId, version, groupName, description, expenseDate, shares);
        }
    }

    public record Deleted(Long expenseId, Long groupId) {
    }

    /** Oluşturma ve güncelleme aynı işlemle yansıtılır: "bu sürümde paylar şöyle". */
    public record GroupExpenseSnapshot(Long expenseId, long version, String groupName, String description,
                                       LocalDate expenseDate, List<Share> shares) {
    }
}
