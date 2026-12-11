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
    /** Kodun dayandığı sistem kategorisi (ör. Grup Harcaması); adı değişebilir, silinemez. */
    SYSTEM_CATEGORY_PROTECTED(HttpStatus.CONFLICT, "\"{0}\" kategorisi uygulama tarafından kullanıldığı için silinemez"),
    /** İşlem tipi (gelir/gider) ile kategori tipi aynı olmalı. */
    CATEGORY_TYPE_MISMATCH(HttpStatus.UNPROCESSABLE_CONTENT, "Seçilen kategori bu işlem tipine uygun değil"),
    /** Silinmiş (pasif) kategori yeni işlemde seçilemez; mevcut işlemlerde kalabilir. */
    CATEGORY_INACTIVE(HttpStatus.UNPROCESSABLE_CONTENT, "Seçilen kategori artık kullanılmıyor, başka bir kategori seçin"),

    /** İşlem yok, başka kullanıcıya ait ya da silinmiş (varlığı sızdırılmaz). */
    TRANSACTION_NOT_FOUND(HttpStatus.NOT_FOUND, "İşlem bulunamadı"),
    /** Abonelik / grup kaynaklı kayıtlar kullanıcı tarafından değiştirilemez ve silinemez. */
    TRANSACTION_NOT_EDITABLE(HttpStatus.CONFLICT, "Bu kayıt {0} üzerinden otomatik oluşturuldu; buradan düzenlenemez veya silinemez"),

    // ---- Abonelikler (3.3) ----
    /** Abonelik yok ya da başka kullanıcıya ait (varlığı sızdırılmaz). */
    SUBSCRIPTION_NOT_FOUND(HttpStatus.NOT_FOUND, "Abonelik bulunamadı"),
    /** Abonelik gider olarak işlenir; gelir kategorisi seçilemez. */
    SUBSCRIPTION_CATEGORY_NOT_EXPENSE(HttpStatus.UNPROCESSABLE_CONTENT, "Abonelik için bir gider kategorisi seçilmeli"),
    /** DB'de de CHECK var; burada alan bazında anlaşılır mesaj için önceden denetlenir. */
    SUBSCRIPTION_END_BEFORE_START(HttpStatus.BAD_REQUEST, "Bitiş tarihi başlangıç tarihinden önce olamaz"),
    /** CANCELLED son durumdur: ne düzenlenir ne de başka duruma geçer (silinebilir). */
    SUBSCRIPTION_CANCELLED(HttpStatus.CONFLICT, "İptal edilmiş abonelik değiştirilemez"),
    /** Bitiş tarihi geçmiş abonelik devam ettirilemez (job zaten iptal edecek). */
    SUBSCRIPTION_ENDED(HttpStatus.UNPROCESSABLE_CONTENT, "Aboneliğin bitiş tarihi geçmiş; devam ettirmek için bitiş tarihini güncelleyin"),

    // ---- Faturalar (3.4) ----
    /** Fatura yok ya da başka kullanıcıya ait (varlığı sızdırılmaz). */
    BILL_NOT_FOUND(HttpStatus.NOT_FOUND, "Fatura bulunamadı"),
    /** Fatura ödenince gider kaydı oluşur; gelir kategorisi seçilemez. */
    BILL_CATEGORY_NOT_EXPENSE(HttpStatus.UNPROCESSABLE_CONTENT, "Fatura için bir gider kategorisi seçilmeli"),
    /** PAID son durumdur: tekrar ödenemez, güncellenemez (silinebilir). */
    BILL_ALREADY_PAID(HttpStatus.CONFLICT, "Bu fatura zaten ödenmiş"),
    /** Gelecek tarihli ödeme kaydedilemez (henüz yapılmamış bir ödeme). */
    BILL_PAID_DATE_IN_FUTURE(HttpStatus.BAD_REQUEST, "Ödeme tarihi bugünden sonra olamaz"),

    // ---- Bütçeler (3.5) ----
    /** Bütçe yok ya da başka kullanıcıya ait (varlığı sızdırılmaz). */
    BUDGET_NOT_FOUND(HttpStatus.NOT_FOUND, "Bütçe bulunamadı"),
    /** Aynı ay ve kategori (ya da toplam) için ikinci bütçe; plan §9.3. */
    BUDGET_ALREADY_EXISTS(HttpStatus.CONFLICT, "{0} için bu ayda zaten bir bütçe var"),
    /** Bütçe harcamayı sınırlar; gelir kategorisine bütçe konmaz. */
    BUDGET_CATEGORY_NOT_EXPENSE(HttpStatus.UNPROCESSABLE_CONTENT, "Bütçe için bir gider kategorisi seçilmeli"),
    BUDGET_COPY_SAME_PERIOD(HttpStatus.BAD_REQUEST, "Kaynak ve hedef ay aynı olamaz"),

    // ---- Job'lar (3.8, yalnızca dev profilindeki elle tetikleme) ----
    JOB_NOT_FOUND(HttpStatus.NOT_FOUND, "\"{0}\" adında bir job yok"),
    /** Kilit başka bir kopyada ya da job son 1 dakika içinde çalıştı (lockAtLeastFor). */
    JOB_LOCKED(HttpStatus.CONFLICT, "\"{0}\" şu anda çalışıyor ya da az önce çalıştı; biraz sonra tekrar deneyin"),

    // ---- Liste filtreleri (400: istemci düzeltebilir) ----
    FILTER_INVALID_DATE_RANGE(HttpStatus.BAD_REQUEST, "Başlangıç tarihi bitiş tarihinden sonra olamaz"),
    FILTER_DATE_RANGE_TOO_LONG(HttpStatus.BAD_REQUEST, "Tarih aralığı en fazla {0} yıl olabilir"),
    FILTER_INVALID_AMOUNT_RANGE(HttpStatus.BAD_REQUEST, "En düşük tutar en yüksek tutardan büyük olamaz"),
    INVALID_SORT_FIELD(HttpStatus.BAD_REQUEST, "\"{0}\" alanına göre sıralanamaz. Geçerli alanlar: {1}");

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
