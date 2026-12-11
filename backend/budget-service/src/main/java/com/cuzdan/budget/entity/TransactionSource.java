package com.cuzdan.budget.entity;

/**
 * İşlemin nereden geldiği (plan §7.2). Kullanıcının düzenleyip silebileceği kaynaklar burada tanımlıdır;
 * API yanıtındaki {@code editable} alanı ve PUT/DELETE kontrolü bu bayraktan gelir.
 */
public enum TransactionSource {

    /** Kullanıcının elle girdiği kayıt. */
    MANUAL(true, "elle girilen kayıt"),
    /**
     * Fatura ödemesiyle oluşan gider (Faz 3.4). Kullanıcı düzenleyebilir: tutarı ya da tarihi düzeltmek normal
     * bir ihtiyaç ve başka bir bakiyeyi bozmaz. Faturadaki paid_amount ödeme anının kaydı olarak kalır.
     */
    BILL(true, "fatura ödemesi"),
    /** Abonelik job'unun ürettiği gider (Faz 3). Sahibi abonelik akışıdır. */
    SUBSCRIPTION(false, "abonelik"),
    /** Grup harcamasındaki payın kişisel gideri (Faz 5). Değişirse grup bakiyesiyle tutarsız olur. */
    GROUP(false, "grup harcaması");

    private final boolean userEditable;
    /** Hata mesajlarında kullanıcıya gösterilen ad. */
    private final String label;

    TransactionSource(boolean userEditable, String label) {
        this.userEditable = userEditable;
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean isUserEditable() {
        return userEditable;
    }
}
