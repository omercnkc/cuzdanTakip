package com.cuzdan.budget.service;

import com.cuzdan.budget.config.CacheNames;
import com.cuzdan.budget.dto.response.CategoryResponse;
import com.cuzdan.budget.mapper.CategoryMapper;
import com.cuzdan.budget.repository.CategoryRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kullanıcının görebildiği tüm kategoriler, Redis'te {@code budget:categories:{userId}} anahtarıyla 1 saat.
 * <p>
 * Ayrı bir bean olmasının sebebi: {@code @Cacheable} Spring proxy'si üzerinden çalışır. CategoryService
 * içinden {@code this.findAll(...)} diye çağrılsaydı proxy atlanır, önbellek hiç devreye girmezdi.
 * Önbelleği temizleyen yerler: CategoryService'teki yazma metotları (kullanıcı bazında),
 * admin sistem kategorisi işlemleri (Faz 2.6, tüm kullanıcılar).
 */
@Component
@RequiredArgsConstructor
public class VisibleCategoriesCache {

    private final CategoryRepository categoryRepository;
    private final CategoryMapper categoryMapper;

    /** Sistem + kullanıcının kendi kategorileri; aktif ve pasif hepsi. Filtreleme çağıran tarafta yapılır. */
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheNames.CATEGORIES, key = "#userId")
    public List<CategoryResponse> findAll(Long userId) {
        return categoryMapper.toResponses(categoryRepository.findVisibleTo(userId));
    }
}
