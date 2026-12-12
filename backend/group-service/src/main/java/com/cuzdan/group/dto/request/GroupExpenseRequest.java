package com.cuzdan.group.dto.request;

import com.cuzdan.group.entity.ExpenseCategory;
import com.cuzdan.group.entity.SplitType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * POST ve PUT /api/groups/{id}/expenses (plan §8.3). Bölüştürme tipine göre dolu olması gereken alan değişir:
 * <ul>
 *   <li>EQUAL → {@code participantIds} (paylar eşit hesaplanır)</li>
 *   <li>EXACT → {@code shares[].amount}</li>
 *   <li>PERCENTAGE → {@code shares[].percent}</li>
 * </ul>
 * Tip ile alanların uyumu ve payların toplamı servis katmanında (SplitCalculator) doğrulanır: Bean Validation
 * tek alana bakar, alanlar arası kurallar için yeri değildir.
 *
 * @param category boşsa OTHER
 */
public record GroupExpenseRequest(
        @NotBlank(message = "Açıklama boş olamaz")
        @Size(max = 255, message = "Açıklama en fazla 255 karakter olabilir")
        String description,

        @NotNull(message = "Tutar zorunlu")
        @DecimalMin(value = "0.01", message = "Tutar 0'dan büyük olmalı")
        @Digits(integer = 13, fraction = 2, message = "Tutar en fazla 13 basamak ve 2 ondalık olabilir")
        BigDecimal amount,

        @NotNull(message = "Ödeyen kişi zorunlu")
        Long paidByUserId,

        ExpenseCategory category,

        @NotNull(message = "Harcama tarihi zorunlu")
        LocalDate expenseDate,

        @NotNull(message = "Bölüştürme tipi zorunlu")
        SplitType splitType,

        @Size(max = 100, message = "En fazla 100 kişi seçilebilir")
        List<Long> participantIds,

        @Size(max = 100, message = "En fazla 100 pay girilebilir")
        List<@Valid @NotNull(message = "Pay boş olamaz") ShareRequest> shares) {

    /**
     * Bir kişinin payı: EXACT'te {@code amount}, PERCENTAGE'de {@code percent} doldurulur.
     */
    public record ShareRequest(
            @NotNull(message = "Paydaki kullanıcı zorunlu")
            Long userId,
            BigDecimal amount,
            BigDecimal percent) {
    }
}
