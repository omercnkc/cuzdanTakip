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
            "Bu harcamayı yalnızca ekleyen kişi veya grup sahibi değiştirebilir"),

    // ---- Gruplar (5.3) ----
    /** Arşivleme, ayrılma ve üye çıkarma için ilgili bakiyeler 0 olmalı (plan §9.3). */
    GROUP_BALANCE_NOT_ZERO(HttpStatus.UNPROCESSABLE_CONTENT, "Bakiye sıfır değil; önce borçlar kapatılmalı"),
    /** Onay bekleyen ödeme, onaylanınca bakiyeyi değiştirir; arşivli grupta da onaylanamazdı. */
    GROUP_PENDING_SETTLEMENTS(HttpStatus.UNPROCESSABLE_CONTENT,
            "Onay bekleyen ödemeler var; önce onaylanmalı ya da reddedilmeli"),
    /** Sahiplik yalnızca grubun aktif bir üyesine devredilebilir. */
    GROUP_NEW_OWNER_NOT_MEMBER(HttpStatus.UNPROCESSABLE_CONTENT,
            "Sahiplik yalnızca grubun aktif bir üyesine devredilebilir"),
    GROUP_ALREADY_OWNER(HttpStatus.UNPROCESSABLE_CONTENT, "Grubun sahibi zaten sensin"),

    // ---- Davetler ve katılma (5.5) ----
    /** Davet yok, başka gruba ait ya da bu kullanıcıya gönderilmemiş (varlığı sızdırılmaz). */
    INVITATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Davet bulunamadı"),
    /** Davet zaten kabul edilmiş, reddedilmiş, iptal edilmiş ya da süresi dolmuş. */
    INVITATION_NOT_PENDING(HttpStatus.CONFLICT, "Bu davet artık yanıtlanamaz"),
    /** Plan §9.3: 410 Gone – kaynak vardı, artık yok. */
    INVITATION_EXPIRED(HttpStatus.GONE, "Davet süresi doldu"),
    INVITATION_ALREADY_PENDING(HttpStatus.CONFLICT, "Bu e-postaya gönderilmiş bekleyen bir davet zaten var"),
    GROUP_ALREADY_MEMBER(HttpStatus.CONFLICT, "Bu kişi zaten grubun üyesi"),
    /** Kod hiçbir grupla eşleşmiyor (yenilenmiş eski kod dahil). */
    INVITE_CODE_INVALID(HttpStatus.NOT_FOUND, "Davet kodu geçersiz"),

    // ---- Üyeler (5.6) ----
    /** Bu kullanıcı grubun aktif üyesi değil (hiç olmamış ya da ayrılmış). */
    GROUP_MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "Üye bulunamadı"),
    /** OWNER kendini çıkaramaz: grup sahipsiz kalırdı. */
    GROUP_CANNOT_REMOVE_SELF(HttpStatus.UNPROCESSABLE_CONTENT,
            "Kendini gruptan çıkaramazsın; ayrılmak için önce sahipliği devret"),
    /** Plan §8.3: OWNER önce sahipliği devretmeli. */
    GROUP_OWNER_MUST_TRANSFER(HttpStatus.UNPROCESSABLE_CONTENT,
            "Grup sahibi ayrılmadan önce sahipliği başka bir üyeye devretmeli");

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
