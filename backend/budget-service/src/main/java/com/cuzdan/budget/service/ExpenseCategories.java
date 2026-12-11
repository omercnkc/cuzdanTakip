package com.cuzdan.budget.service;

import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Abonelik ve faturanın kategori kuralı: kullanıcıya görünür (değilse 404), GİDER tipinde (değilse 422) ve
 * aktif. Güncellemede kategori değişmiyorsa pasif olması sorun değildir (TransactionService ile aynı kural):
 * sonradan pasifleşen kategorideki kaydın tutarı düzeltilebilsin.
 */
@Component
@RequiredArgsConstructor
class ExpenseCategories {

    private final CategoryRepository categoryRepository;

    /**
     * @param current        güncellemede mevcut kategori, oluşturmada null
     * @param notExpenseCode gelir kategorisi seçilince dönecek kaynağa özel hata kodu
     */
    Category resolve(Long userId, Long categoryId, Category current, BudgetErrorCode notExpenseCode) {
        boolean unchanged = current != null && current.getId().equals(categoryId);
        Category category = unchanged ? current : categoryRepository.findVisibleById(categoryId, userId)
                .orElseThrow(() -> new ResourceNotFoundException(BudgetErrorCode.CATEGORY_NOT_FOUND));

        if (category.getType() != TransactionType.EXPENSE) {
            throw new BusinessException(notExpenseCode);
        }
        if (!unchanged && !category.isActive()) {
            throw new BusinessException(BudgetErrorCode.CATEGORY_INACTIVE);
        }
        return category;
    }
}
