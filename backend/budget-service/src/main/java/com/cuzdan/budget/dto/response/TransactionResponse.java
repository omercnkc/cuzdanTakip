package com.cuzdan.budget.dto.response;

import com.cuzdan.budget.entity.PaymentMethod;
import com.cuzdan.budget.entity.TransactionSource;
import com.cuzdan.budget.entity.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Gelir/gider kaydı (plan §8.2 örnek yanıtı).
 *
 * @param sourceRefId ilgili abonelik / fatura / grup harcaması id'si; MANUAL'da null
 * @param editable    false ise kayıt otomatik oluşturulmuştur; frontend düzenle/sil butonlarını gizler
 *                    ve kaynak rozetini gösterir
 */
public record TransactionResponse(Long id, TransactionType type, CategorySummary category, BigDecimal amount,
                                  String currency, LocalDate transactionDate, String description,
                                  PaymentMethod paymentMethod, TransactionSource source, Long sourceRefId,
                                  boolean editable) {

    /** Listede kategori rozetini çizmek için yeterli bilgi; ayrı istek gerekmez. */
    public record CategorySummary(Long id, String name, String icon, String color) {
    }
}
