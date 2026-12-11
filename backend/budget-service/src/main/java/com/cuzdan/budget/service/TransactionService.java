package com.cuzdan.budget.service;

import com.cuzdan.budget.dto.request.TransactionFilter;
import com.cuzdan.budget.dto.request.TransactionRequest;
import com.cuzdan.budget.dto.response.TransactionListResponse;
import com.cuzdan.budget.dto.response.TransactionResponse;
import com.cuzdan.budget.dto.response.TransactionTotals;
import com.cuzdan.budget.repository.TransactionSpecifications;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.web.PageResponse;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.Transaction;
import com.cuzdan.budget.entity.TransactionType;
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
 * Bütçe eşiği (3.6): gider eklenince, güncellenince ve silinince ilgili ayın bütçeleri kontrol edilir
 * ({@link BudgetThresholdChecker}). Faz 4: dashboard/rapor önbelleği temizliği.
 */
@Service
@RequiredArgsConstructor
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final CategoryRepository categoryRepository;
    private final TransactionMapper transactionMapper;
    private final BudgetThresholdChecker budgetThresholdChecker;
    private final Clock clock;
    private final UserCacheEvictor userCaches;

    /** Tarih aralığı üst sınırı (plan §15). Yalnızca iki uç birlikte verildiğinde uygulanır. */
    static final int MAX_RANGE_YEARS = 2;

    /**
     * Filtreli, sayfalı liste ve filtreye uyan tüm kayıtların toplamları. Sayfa ve toplam aynı
     * Specification ile sorgulanır; ikisi her zaman aynı kayıt kümesini anlatır.
     */
    @Transactional(readOnly = true)
    public TransactionListResponse list(Long userId, TransactionFilter filter, Pageable pageable) {
        validateRanges(filter);
        Specification<Transaction> spec = toSpecification(userId, filter);

        Page<Transaction> page = transactionRepository.findAll(spec, TransactionSorts.sanitize(pageable));
        TransactionTotals totals = transactionRepository.sumTotals(spec);
        return new TransactionListResponse(PageResponse.of(page, transactionMapper::toResponse), totals);
    }

    @Transactional(readOnly = true)
    public TransactionResponse get(Long userId, Long id) {
        return transactionMapper.toResponse(findOwned(userId, id));
    }

    @Transactional
    public TransactionResponse create(Long userId, TransactionRequest request) {
        userCaches.evict(userId);
        Category category = resolveCategory(userId, request, null);
        Transaction transaction = transactionRepository.save(Transaction.createManual(userId, category,
                request.type(), request.amount(), request.transactionDate(), request.description(),
                request.paymentMethod()));
        if (transaction.getType() == TransactionType.EXPENSE) {
            budgetThresholdChecker.check(userId, transaction.getTransactionDate());
        }
        return transactionMapper.toResponse(transaction);
    }

    @Transactional
    public TransactionResponse update(Long userId, Long id, TransactionRequest request) {
        userCaches.evict(userId);
        Transaction transaction = findEditable(userId, id);
        Category category = resolveCategory(userId, request, transaction.getCategory());
        // Eski ay da kontrol edilir: gider başka aya taşındıysa ya da gelire çevrildiyse oradaki seviye düşer
        List<LocalDate> affected = new ArrayList<>(2);
        if (transaction.getType() == TransactionType.EXPENSE) {
            affected.add(transaction.getTransactionDate());
        }
        transaction.update(category, request.type(), request.amount(), request.transactionDate(),
                request.description(), request.paymentMethod());
        if (transaction.getType() == TransactionType.EXPENSE) {
            affected.add(transaction.getTransactionDate());
        }
        if (!affected.isEmpty()) {
            budgetThresholdChecker.check(userId, affected);
        }
        // save gerekmez: değişiklikleri Hibernate commit sırasında yazar (dirty checking)
        return transactionMapper.toResponse(transaction);
    }

    /** Soft delete: satır kalır, deleted_at dolar; bundan sonra hiçbir JPQL sorgusunda görünmez. */
    @Transactional
    public void delete(Long userId, Long id) {
        userCaches.evict(userId);
        Transaction transaction = findEditable(userId, id);
        transaction.softDelete(Instant.now(clock));
        if (transaction.getType() == TransactionType.EXPENSE) {
            // Yalnızca seviye düşürür: eşik yeniden aşılırsa kullanıcı tekrar uyarılsın
            budgetThresholdChecker.check(userId, transaction.getTransactionDate());
        }
    }

    private static void validateRanges(TransactionFilter filter) {
        LocalDate start = filter.startDate();
        LocalDate end = filter.endDate();
        if (start != null && end != null) {
            if (start.isAfter(end)) {
                throw new BaseException(BudgetErrorCode.FILTER_INVALID_DATE_RANGE);
            }
            if (end.isAfter(start.plusYears(MAX_RANGE_YEARS))) {
                throw new BaseException(BudgetErrorCode.FILTER_DATE_RANGE_TOO_LONG, MAX_RANGE_YEARS);
            }
        }
        if (filter.minAmount() != null && filter.maxAmount() != null
                && filter.minAmount().compareTo(filter.maxAmount()) > 0) {
            throw new BaseException(BudgetErrorCode.FILTER_INVALID_AMOUNT_RANGE);
        }
    }

    /** Sahiplik her zaman; diğerleri yalnızca doluysa. */
    private static Specification<Transaction> toSpecification(Long userId, TransactionFilter filter) {
        List<Specification<Transaction>> specs = new ArrayList<>();
        specs.add(TransactionSpecifications.ownedBy(userId));
        if (filter.type() != null) {
            specs.add(TransactionSpecifications.hasType(filter.type()));
        }
        if (filter.categoryIds() != null && !filter.categoryIds().isEmpty()) {
            specs.add(TransactionSpecifications.categoryIn(filter.categoryIds()));
        }
        if (filter.startDate() != null) {
            specs.add(TransactionSpecifications.dateFrom(filter.startDate()));
        }
        if (filter.endDate() != null) {
            specs.add(TransactionSpecifications.dateTo(filter.endDate()));
        }
        if (filter.minAmount() != null) {
            specs.add(TransactionSpecifications.amountMin(filter.minAmount()));
        }
        if (filter.maxAmount() != null) {
            specs.add(TransactionSpecifications.amountMax(filter.maxAmount()));
        }
        if (filter.paymentMethod() != null) {
            specs.add(TransactionSpecifications.hasPaymentMethod(filter.paymentMethod()));
        }
        if (filter.source() != null) {
            specs.add(TransactionSpecifications.hasSource(filter.source()));
        }
        if (StringUtils.hasText(filter.q())) {
            specs.add(TransactionSpecifications.descriptionContains(filter.q()));
        }
        return Specification.allOf(specs);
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
