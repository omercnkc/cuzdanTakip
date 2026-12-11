package com.cuzdan.budget.mapper;

import com.cuzdan.budget.dto.response.CategorySummary;
import com.cuzdan.budget.dto.response.TransactionResponse;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.Transaction;
import org.mapstruct.Mapper;

/**
 * Transaction → DTO. {@code editable} alanı Transaction.isEditable()'dan (kaynağa göre) gelir.
 * Kategori, sorguda birlikte yüklenmiş olmalıdır (TransactionRepository'de @EntityGraph).
 */
@Mapper
public interface TransactionMapper {

    TransactionResponse toResponse(Transaction transaction);

    CategorySummary toCategorySummary(Category category);
}
