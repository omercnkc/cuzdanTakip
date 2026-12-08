package com.cuzdan.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Her hata kodu; makinenin okuyacağı kodu, dönülecek HTTP durumunu ve varsayılan mesajı taşır.
 * Servisler kendi enum'larını bu arayüzle yazar (ör. {@code BudgetErrorCode.CATEGORY_NOT_FOUND}).
 * Mesaj {@link java.text.MessageFormat} kalıbıdır: "{0} bulunamadı".
 */
public interface ErrorCode {

    /** Frontend'in kontrol edeceği sabit kod, ör. {@code USER_EMAIL_EXISTS}. Enum'larda name() yeterlidir. */
    String code();

    HttpStatus httpStatus();

    String defaultMessage();
}
