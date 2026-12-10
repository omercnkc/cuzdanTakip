package com.cuzdan.budget.service;

import com.cuzdan.budget.config.CacheNames;
import com.cuzdan.budget.dto.request.CategoryCreateRequest;
import com.cuzdan.budget.dto.request.CategoryUpdateRequest;
import com.cuzdan.budget.dto.response.AdminCategoryResponse;
import com.cuzdan.budget.dto.response.CategoryDeleteResponse;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.SystemCategoryCodes;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.CategoryMapper;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sistem kategorilerinin yönetimi (plan §8.2 Admin, §13.2). Sistem kategorileri her kullanıcının
 * önbelleğindeki listede bulunduğu için yazma işlemleri TÜM kullanıcıların kategori önbelleğini temizler
 * (allEntries: Redis'te SCAN ile budget:categories:*; transaction'a duyarlı, commit sonrası).
 * Admin işlemleri seyrek olduğu için önbelleğin tamamen boşalması sorun değildir.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminCategoryService {

    private final CategoryRepository categoryRepository;
    private final TransactionRepository transactionRepository;
    private final CategoryMapper categoryMapper;

    /** Pasifler dahil tüm sistem kategorileri. Önbelleğe alınmaz: admin ekranı her zaman güncel veriyi görür. */
    @Transactional(readOnly = true)
    public List<AdminCategoryResponse> list(TransactionType type) {
        return categoryMapper.toAdminResponses(categoryRepository.findSystem()).stream()
                .filter(c -> type == null || c.type() == type)
                .toList();
    }

    /**
     * Aynı tipte aynı adlı sistem kategorisi varsa 409; pasifse yeniden aktifleşir. Kullanıcıların
     * kendi kategorilerine bakılmaz: tek bir kullanıcının kaydı sistem kategorisi eklemeyi engellememeli.
     */
    @Transactional
    @CacheEvict(cacheNames = CacheNames.CATEGORIES, allEntries = true)
    public AdminCategoryResponse create(Long adminId, CategoryCreateRequest request) {
        String name = request.name().trim();
        Optional<Category> existing = categoryRepository.findSystemByTypeAndName(request.type(), name);

        if (existing.isEmpty()) {
            Category category = categoryRepository.save(
                    Category.createSystem(name, request.type(), request.icon(), request.color()));
            log.info("Sistem kategorisi oluşturuldu: categoryId={}, adminId={}", category.getId(), adminId);
            return categoryMapper.toAdminResponse(category);
        }
        Category category = existing.get();
        if (category.isActive()) {
            throw new ConflictException(BudgetErrorCode.CATEGORY_NAME_EXISTS, name);
        }
        category.update(name, request.icon(), request.color());
        category.reactivate();
        log.info("Sistem kategorisi yeniden aktifleştirildi: categoryId={}, adminId={}", category.getId(), adminId);
        return categoryMapper.toAdminResponse(category);
    }

    /** Korunan kategoriler de düzenlenebilir: kod değişmediği için onlara dayanan akışlar etkilenmez. */
    @Transactional
    @CacheEvict(cacheNames = CacheNames.CATEGORIES, allEntries = true)
    public AdminCategoryResponse update(Long adminId, Long id, CategoryUpdateRequest request) {
        Category category = findSystem(id);
        String name = request.name().trim();

        categoryRepository.findSystemByTypeAndName(category.getType(), name)
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw new ConflictException(BudgetErrorCode.CATEGORY_NAME_EXISTS, name);
                });
        category.update(name, request.icon(), request.color());
        log.info("Sistem kategorisi güncellendi: categoryId={}, adminId={}", id, adminId);
        return categoryMapper.toAdminResponse(category);
    }

    /** Kod tarafından kullanılan kategori → 409. Herhangi bir kullanıcının işleminde geçiyorsa pasifleşir. */
    @Transactional
    @CacheEvict(cacheNames = CacheNames.CATEGORIES, allEntries = true)
    public CategoryDeleteResponse delete(Long adminId, Long id) {
        Category category = findSystem(id);
        if (SystemCategoryCodes.isProtected(category.getCode())) {
            throw new ConflictException(BudgetErrorCode.SYSTEM_CATEGORY_PROTECTED, category.getName());
        }
        // Faz 3: abonelik, fatura ve bütçe tabloları da kontrol edilmeli (CategoryService.isUsed ile birlikte)
        if (transactionRepository.existsByCategoryIdIncludingDeleted(id)) {
            category.deactivate();
            log.info("Sistem kategorisi pasifleştirildi (kullanımda): categoryId={}, adminId={}", id, adminId);
            return CategoryDeleteResponse.deactivated(id);
        }
        categoryRepository.delete(category);
        log.info("Sistem kategorisi silindi: categoryId={}, adminId={}", id, adminId);
        return CategoryDeleteResponse.deleted(id);
    }

    /** Kullanıcı kategorisinin id'si bu uç noktadan yönetilemez → 404. */
    private Category findSystem(Long id) {
        return categoryRepository.findSystemById(id)
                .orElseThrow(() -> new ResourceNotFoundException(BudgetErrorCode.CATEGORY_NOT_FOUND));
    }
}
