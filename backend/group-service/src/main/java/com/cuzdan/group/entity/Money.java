package com.cuzdan.group.entity;

import java.math.BigDecimal;

/** Para tutarlarının ortak ölçeği: kolonlar DECIMAL(15,2). */
final class Money {

    static final int SCALE = 2;

    private Money() {
    }

    /**
     * Tutarı 2 ondalığa getirir. JSON'dan gelen 100, 100.0 ve 100.00 aynı sayıdır ama BigDecimal'de ölçekleri
     * farklıdır; normalize edilmezse aynı kayıt kaydedilirken "100", veritabanından okununca "100.00" olur ve olay
     * yükü ile yanıtlar istemcinin yazım biçimine göre değişir. Yuvarlama modu verilmez: tutarlar daha önce
     * "en fazla 2 ondalık" diye doğrulandığı için kesir kaybı olamaz, olursa ArithmeticException ile hata görünür.
     */
    static BigDecimal normalize(BigDecimal amount) {
        return amount.setScale(SCALE);
    }
}
