package com.cuzdan.budget.exception;

import com.cuzdan.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/** budget-service'e özel hata kodları (plan §9.3). Ortak kodlar common-lib'deki CommonErrorCode'dadır. */
public enum BudgetErrorCode implements ErrorCode {

    /** Kategori yok ya da başka kullanıcıya ait (varlığı sızdırılmaz). */
    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "Kategori bulunamadı"),
    /** Aynı tipte aynı adlı bir sistem kategorisi ya da kullanıcının kendi kategorisi var. */
    CATEGORY_NAME_EXISTS(HttpStatus.CONFLICT, "\"{0}\" adında bir kategori zaten var"),
    /** Sistem kategorileri herkese görünür ama yalnızca admin değiştirir. */
    SYSTEM_CATEGORY_READ_ONLY(HttpStatus.FORBIDDEN, "Sistem kategorileri değiştirilemez veya silinemez"),
    /** İşlem tipi (gelir/gider) ile kategori tipi aynı olmalı. */
    CATEGORY_TYPE_MISMATCH(HttpStatus.UNPROCESSABLE_CONTENT, "Seçilen kategori bu işlem tipine uygun değil"),
    /** Silinmiş (pasif) kategori yeni işlemde seçilemez; mevcut işlemlerde kalabilir. */
    CATEGORY_INACTIVE(HttpStatus.UNPROCESSABLE_CONTENT, "Seçilen kategori artık kullanılmıyor, başka bir kategori seçin"),

    /** İşlem yok, başka kullanıcıya ait ya da silinmiş (varlığı sızdırılmaz). */
    TRANSACTION_NOT_FOUND(HttpStatus.NOT_FOUND, "İşlem bulunamadı"),
    /** Abonelik / grup kaynaklı kayıtlar kullanıcı tarafından değiştirilemez ve silinemez. */
    TRANSACTION_NOT_EDITABLE(HttpStatus.CONFLICT, "Bu kayıt {0} üzerinden otomatik oluşturuldu; buradan düzenlenemez veya silinemez");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    BudgetErrorCode(HttpStatus httpStatus, String defaultMessage) {
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }

    @Override
    public String defaultMessage() {
        return defaultMessage;
    }
}
