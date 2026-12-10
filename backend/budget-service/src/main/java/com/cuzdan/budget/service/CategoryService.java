package com.cuzdan.budget.service;

import com.cuzdan.budget.config.CacheNames;
import com.cuzdan.budget.dto.request.CategoryCreateRequest;
import com.cuzdan.budget.dto.request.CategoryUpdateRequest;
import com.cuzdan.budget.dto.response.CategoryDeleteResponse;
import com.cuzdan.budget.dto.response.CategoryResponse;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.CategoryMapper;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ForbiddenException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kullanıcının kategorileri (plan §8.2). Sistem kategorileri burada salt okunurdur; admin Faz 2.6'da yönetir.
 * Yazma metotları kullanıcının önbellek kaydını siler; önbellek transaction'a duyarlı olduğu için
 * silme commit'ten sonra yapılır (rollback'te önbellek boşuna silinmez).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final TransactionRepository transactionRepository;
    private final CategoryMapper categoryMapper;
    private final VisibleCategoriesCache visibleCategoriesCache;

    /**
     * @param type            null ise iki tip de döner
     * @param includeInactive false ise pasif (silinmiş ama kullanılan) kategoriler gizlenir
     */
    public List<CategoryResponse> list(Long userId, TransactionType type, boolean includeInactive) {
        return visibleCategoriesCache.findAll(userId).stream()
                .filter(c -> type == null || c.type() == type)
                .filter(c -> includeInactive || c.active())
                .toList();
    }

    /**
     * Aynı tipte aynı adlı sistem ya da kendi kategorisi varsa 409. Tek istisna: kullanıcının kendi
     * pasif kategorisi. O yeniden aktifleşir ve yeni ikon/renk uygulanır (kullanıcı göremediği bir
     * kayıt yüzünden ekleme yapamaz hale gelmesin).
     */
    @Transactional
    @CacheEvict(cacheNames = CacheNames.CATEGORIES, key = "#userId")
    public CategoryResponse create(Long userId, CategoryCreateRequest request) {
        String name = request.name().trim();
        List<Category> sameName = categoryRepository.findSameName(userId, request.type(), name);

        if (sameName.isEmpty()) {
            Category category = categoryRepository.save(
                    Category.createForUser(userId, name, request.type(), request.icon(), request.color()));
            return categoryMapper.toResponse(category);
        }
        if (sameName.size() == 1 && sameName.getFirst().isOwnedBy(userId) && !sameName.getFirst().isActive()) {
            Category category = sameName.getFirst();
            category.update(name, request.icon(), request.color());
            category.reactivate();
            log.info("Pasif kategori yeniden aktifleştirildi: categoryId={}", category.getId());
            return categoryMapper.toResponse(category);
        }
        throw new ConflictException(BudgetErrorCode.CATEGORY_NAME_EXISTS, name);
    }

    @Transactional
    @CacheEvict(cacheNames = CacheNames.CATEGORIES, key = "#userId")
    public CategoryResponse update(Long userId, Long id, CategoryUpdateRequest request) {
        Category category = findOwned(userId, id);
        String name = request.name().trim();

        boolean nameTaken = categoryRepository.findSameName(userId, category.getType(), name).stream()
                .anyMatch(other -> !other.getId().equals(id));
        if (nameTaken) {
            throw new ConflictException(BudgetErrorCode.CATEGORY_NAME_EXISTS, name);
        }
        category.update(name, request.icon(), request.color());
        return categoryMapper.toResponse(category);
    }

    /** İşlemlerde kullanılıyorsa pasifleştirilir (FK ve geçmiş kayıtlar korunur), değilse silinir. */
    @Transactional
    @CacheEvict(cacheNames = CacheNames.CATEGORIES, key = "#userId")
    public CategoryDeleteResponse delete(Long userId, Long id) {
        Category category = findOwned(userId, id);
        if (isUsed(id)) {
            category.deactivate();
            return CategoryDeleteResponse.deactivated(id);
        }
        categoryRepository.delete(category);
        return CategoryDeleteResponse.deleted(id);
    }

    /**
     * Kategori bir kayıtta kullanılıyor mu (soft delete edilmiş işlemler dahil; FK onları da gösterir).
     * Faz 3: abonelik, fatura ve bütçe tabloları gelince buraya eklenmeli; yoksa silme FK hatası verir.
     */
    private boolean isUsed(Long categoryId) {
        return transactionRepository.existsByCategoryIdIncludingDeleted(categoryId);
    }

    /** Sistem kategorisi → 403 (zaten herkese görünür); başkasının ya da olmayan kategori → 404. */
    private Category findOwned(Long userId, Long id) {
        Category category = categoryRepository.findVisibleById(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException(BudgetErrorCode.CATEGORY_NOT_FOUND));
        if (category.isSystem()) {
            throw new ForbiddenException(BudgetErrorCode.SYSTEM_CATEGORY_READ_ONLY);
        }
        return category;
    }
}
