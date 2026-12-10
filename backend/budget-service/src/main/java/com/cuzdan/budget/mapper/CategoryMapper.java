package com.cuzdan.budget.mapper;

import com.cuzdan.budget.dto.response.AdminCategoryResponse;
import com.cuzdan.budget.dto.response.CategoryResponse;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.SystemCategoryCodes;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Category → DTO. Ters yön bilerek yok: ad kırpma ve renk normalleştirme Category.createForUser / update içinde.
 * {@code system} alanı Category.isSystem()'den, {@code active} alanı isActive()'den gelir.
 */
@Mapper(imports = SystemCategoryCodes.class)
public interface CategoryMapper {

    CategoryResponse toResponse(Category category);

    List<CategoryResponse> toResponses(List<Category> categories);

    @Mapping(target = "deletable", expression = "java(!SystemCategoryCodes.isProtected(category.getCode()))")
    AdminCategoryResponse toAdminResponse(Category category);

    List<AdminCategoryResponse> toAdminResponses(List<Category> categories);
}
