package com.cuzdan.group.dto.response;

import com.cuzdan.group.entity.ExpenseCategory;
import com.cuzdan.group.entity.SplitType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Harcama detayı (GET /{expenseId}, POST, PUT yanıtı). Adlar group_members'taki kopyadan gelir; gruptan ayrılmış
 * üyenin adı da görünür.
 *
 * @param editable isteği yapan düzenleyip silebilir mi (ekleyen ya da OWNER, grup aktif); frontend butonları buna
 *                 göre gösterir, asıl kontrol yine sunucuda yapılır
 */
public record GroupExpenseResponse(
        Long id,
        String description,
        BigDecimal amount,
        String currency,
        ExpenseCategory category,
        LocalDate expenseDate,
        SplitType splitType,
        Long paidByUserId,
        String paidByName,
        Long createdBy,
        String createdByName,
        boolean editable,
        Instant createdAt,
        Instant updatedAt,
        List<Share> shares) {

    /** @param percent yalnızca PERCENTAGE'de dolu */
    public record Share(Long userId, String displayName, BigDecimal amount, BigDecimal percent) {
    }
}
