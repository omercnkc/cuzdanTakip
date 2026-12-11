package com.cuzdan.budget.mapper;

import com.cuzdan.budget.dto.response.BillResponse;
import com.cuzdan.budget.dto.response.CategorySummary;
import com.cuzdan.budget.entity.Bill;
import com.cuzdan.budget.entity.Category;
import org.mapstruct.Mapper;

/** Bill → DTO. Kategori, sorguda birlikte yüklenmiş olmalıdır (BillRepository'de @EntityGraph). */
@Mapper
public interface BillMapper {

    BillResponse toResponse(Bill bill);

    CategorySummary toCategorySummary(Category category);
}
