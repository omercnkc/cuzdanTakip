package com.cuzdan.budget.mapper;

import com.cuzdan.budget.dto.response.CategoryResponse;
import com.cuzdan.budget.entity.Category;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * Category → DTO. Ters yön bilerek yok: ad kırpma ve renk normalleştirme Category.createForUser / update içinde.
 * {@code system} alanı Category.isSystem()'den, {@code active} alanı isActive()'den gelir.
 */
@Mapper
public interface CategoryMapper {

    CategoryResponse toResponse(Category category);

    List<CategoryResponse> toResponses(List<Category> categories);
}
