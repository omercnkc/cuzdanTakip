package com.cuzdan.group.exception;

import com.cuzdan.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/** group-service'e özel hata kodları (plan §9.3). Ortak kodlar common-lib'deki CommonErrorCode'dadır. */
public enum GroupErrorCode implements ErrorCode {

    // ---- Yetki (5.2) ----
    /** Bu kimlikte grup yok. */
    GROUP_NOT_FOUND(HttpStatus.NOT_FOUND, "Grup bulunamadı"),
    /** Grup var ama kullanıcı aktif üyesi değil (hiç katılmamış, ayrılmış ya da hesabı pasif). */
    GROUP_NOT_MEMBER(HttpStatus.FORBIDDEN, "Bu grubun üyesi değilsin"),
    /** Grubu düzenleme, üye çıkarma, davet gönderme gibi işlemler yalnızca OWNER'ındır. */
    GROUP_OWNER_REQUIRED(HttpStatus.FORBIDDEN, "Bu işlemi yalnızca grup sahibi yapabilir"),
    /** Arşivlenmiş grup salt okunurdur: geçmiş görülür, yeni kayıt ve değişiklik yapılamaz. */
    GROUP_ARCHIVED(HttpStatus.CONFLICT, "Grup arşivlenmiş; değişiklik yapılamaz"),
    /** Harcama yok, başka gruba ait ya da silinmiş (varlığı sızdırılmaz). */
    GROUP_EXPENSE_NOT_FOUND(HttpStatus.NOT_FOUND, "Harcama bulunamadı"),
    /** Harcamayı yalnızca ekleyen kişi ya da grubun OWNER'ı değiştirebilir veya silebilir. */
    GROUP_EXPENSE_EDIT_FORBIDDEN(HttpStatus.FORBIDDEN,
            "Bu harcamayı yalnızca ekleyen kişi veya grup sahibi değiştirebilir");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    GroupErrorCode(HttpStatus httpStatus, String defaultMessage) {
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
