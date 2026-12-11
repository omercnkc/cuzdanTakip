package com.cuzdan.budget.mapper;

import com.cuzdan.budget.dto.response.BudgetResponse;
import com.cuzdan.budget.dto.response.CategorySummary;
import com.cuzdan.budget.entity.Budget;
import com.cuzdan.budget.entity.Category;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Budget → DTO. Dönem ayın 1'i olarak saklanır, API'de "2026-12" (YearMonth) olarak gider. */
@Mapper
public interface BudgetMapper {

    @Mapping(target = "period", source = "periodMonth")
    BudgetResponse toResponse(Budget budget);

    CategorySummary toCategorySummary(Category category);
}
