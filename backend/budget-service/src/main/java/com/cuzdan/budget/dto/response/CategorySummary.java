package com.cuzdan.budget.dto.response;

/** Listede kategori rozetini çizmek için yeterli bilgi; ayrı istek gerekmez (işlem ve abonelik yanıtları). */
public record CategorySummary(Long id, String name, String icon, String color) {
}
