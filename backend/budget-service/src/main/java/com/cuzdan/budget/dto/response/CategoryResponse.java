package com.cuzdan.budget.dto.response;

import com.cuzdan.budget.entity.TransactionType;

/**
 * Kategori. Redis önbelleğinde de bu biçimde (tip bilgili JSON) saklanır; alan eklenip çıkarılırsa
 * önbellekteki eski kayıtlar en geç TTL (1 saat) sonunda yenilenir.
 *
 * @param system true ise sistem kategorisi: kullanıcı düzenleyemez/silemez
 * @param active false ise silinmiş ama geçmiş işlemlerde kullanılan kategori; yeni işlemde seçilemez
 */
public record CategoryResponse(Long id, String name, TransactionType type, String icon, String color,
                               boolean system, boolean active) {
}
