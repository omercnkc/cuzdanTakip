package com.cuzdan.group.entity;

/**
 * Grup harcaması kategorisi (kişisel kategorilerden bağımsız, sabit liste). Kişisel kategoriler veritabanında adı
 * ve rengiyle tutulur; buradaki liste sabit olduğu için Türkçe ad ve grafik rengi enum'da durur (grafik yanıtları).
 */
public enum ExpenseCategory {
    FOOD("Yemek", "#22c55e"),
    RENT("Kira", "#6366f1"),
    TRAVEL("Seyahat", "#0ea5e9"),
    BILLS("Faturalar", "#f59e0b"),
    SHOPPING("Alışveriş", "#ec4899"),
    OTHER("Diğer", "#94a3b8");

    private final String label;
    private final String color;

    ExpenseCategory(String label, String color) {
        this.label = label;
        this.color = color;
    }

    public String label() {
        return label;
    }

    /** #RRGGBB */
    public String color() {
        return color;
    }
}
