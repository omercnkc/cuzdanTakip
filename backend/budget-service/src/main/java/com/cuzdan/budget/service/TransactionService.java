package com.cuzdan.budget.service;

import com.cuzdan.budget.dto.request.TransactionRequest;
import com.cuzdan.budget.dto.response.TransactionResponse;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.Transaction;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.TransactionMapper;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gelir/gider kayıtlarının tekil işlemleri (plan §8.2). Liste ve filtreleme Faz 2.5'te.
 * <ul>
 *   <li>Sahiplik: kayıt yalnızca sahibine görünür; başkasının ya da silinmiş kayıt → 404</li>
 *   <li>Düzenlenebilirlik: kaynağa göre (TransactionSource); abonelik/grup kayıtları → 409</li>
 *   <li>Kategori: kullanıcıya görünür, işlemle aynı tipte ve aktif olmalı</li>
 * </ul>
 * Faz 3.6: create/update sonrası bütçe eşiği kontrolü. Faz 4: dashboard/rapor önbelleği temizliği.
 */
@Service
@RequiredArgsConstructor
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final CategoryRepository categoryRepository;
    private final TransactionMapper transactionMapper;
    private final Clock clock;

    @Transactional(readOnly = true)
    public TransactionResponse get(Long userId, Long id) {
        return transactionMapper.toResponse(findOwned(userId, id));
    }

    @Transactional
    public TransactionResponse create(Long userId, TransactionRequest request) {
        Category category = resolveCategory(userId, request, null);
        Transaction transaction = transactionRepository.save(Transaction.createManual(userId, category,
                request.type(), request.amount(), request.transactionDate(), request.description(),
                request.paymentMethod()));
        return transactionMapper.toResponse(transaction);
    }

    @Transactional
    public TransactionResponse update(Long userId, Long id, TransactionRequest request) {
        Transaction transaction = findEditable(userId, id);
        Category category = resolveCategory(userId, request, transaction.getCategory());
        transaction.update(category, request.type(), request.amount(), request.transactionDate(),
                request.description(), request.paymentMethod());
        // save gerekmez: değişiklikleri Hibernate commit sırasında yazar (dirty checking)
        return transactionMapper.toResponse(transaction);
    }

    /** Soft delete: satır kalır, deleted_at dolar; bundan sonra hiçbir JPQL sorgusunda görünmez. */
    @Transactional
    public void delete(Long userId, Long id) {
        findEditable(userId, id).softDelete(Instant.now(clock));
    }

    private Transaction findOwned(Long userId, Long id) {
        return transactionRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException(BudgetErrorCode.TRANSACTION_NOT_FOUND));
    }

    /** Abonelik ve grup kaynaklı kayıtların sahibi o akışlardır; kullanıcı değiştirirse bakiyeler tutmaz. */
    private Transaction findEditable(Long userId, Long id) {
        Transaction transaction = findOwned(userId, id);
        if (!transaction.isEditable()) {
            throw new ConflictException(BudgetErrorCode.TRANSACTION_NOT_EDITABLE,
                    transaction.getSource().label());
        }
        return transaction;
    }

    /**
     * @param current güncellemede işlemin mevcut kategorisi. Kategori değişmiyorsa pasif olması sorun
     *                değildir: pasifleşmiş kategorideki eski bir kaydın açıklamasını düzeltmek için
     *                kategoriyi değiştirmek gerekmesin.
     */
    private Category resolveCategory(Long userId, TransactionRequest request, Category current) {
        boolean unchanged = current != null && current.getId().equals(request.categoryId());
        Category category = unchanged ? current : categoryRepository.findVisibleById(request.categoryId(), userId)
                .orElseThrow(() -> new ResourceNotFoundException(BudgetErrorCode.CATEGORY_NOT_FOUND));

        if (category.getType() != request.type()) {
            throw new BusinessException(BudgetErrorCode.CATEGORY_TYPE_MISMATCH);
        }
        if (!unchanged && !category.isActive()) {
            throw new BusinessException(BudgetErrorCode.CATEGORY_INACTIVE);
        }
        return category;
    }
}
