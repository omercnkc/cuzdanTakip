package com.cuzdan.budget.dto.response;

/**
 * DELETE /api/categories/{id} sonucu. Frontend {@code DEACTIVATED} durumunda
 * "Kategori işlemlerde kullanıldığı için pasifleştirildi" mesajını gösterir.
 */
public record CategoryDeleteResponse(Long id, Result result) {

    public enum Result {
        /** Hiç kullanılmamıştı, kalıcı olarak silindi. */
        DELETED,
        /** İşlemlerde kullanılıyor; pasifleştirildi, geçmiş kayıtlar kategorisini korur. */
        DEACTIVATED
    }

    public static CategoryDeleteResponse deleted(Long id) {
        return new CategoryDeleteResponse(id, Result.DELETED);
    }

    public static CategoryDeleteResponse deactivated(Long id) {
        return new CategoryDeleteResponse(id, Result.DEACTIVATED);
    }
}
