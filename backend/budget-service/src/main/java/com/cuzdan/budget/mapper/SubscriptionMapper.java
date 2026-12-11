package com.cuzdan.budget.mapper;

import com.cuzdan.budget.dto.response.CategorySummary;
import com.cuzdan.budget.dto.response.SubscriptionResponse;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.Subscription;
import org.mapstruct.Mapper;

/**
 * Subscription → DTO. {@code monthlyCost} entity'deki getMonthlyCost()'tan gelir.
 * Kategori, sorguda birlikte yüklenmiş olmalıdır (SubscriptionRepository'de @EntityGraph).
 */
@Mapper
public interface SubscriptionMapper {

    SubscriptionResponse toResponse(Subscription subscription);

    CategorySummary toCategorySummary(Category category);
}
