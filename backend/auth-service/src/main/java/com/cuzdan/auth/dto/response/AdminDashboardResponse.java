package com.cuzdan.auth.dto.response;

/**
 * GET /api/admin/dashboard (plan §14.3 A1). Yalnızca toplu sayılar (plan §13.2 gizlilik kuralı). budget veya
 * group-service'e ulaşılamazsa ilgili bölümün alanları null döner; panelin geri kalanı yine gösterilir.
 */
public record AdminDashboardResponse(Users users, Budget budget, Groups groups) {

    /** auth-service'in kendi verisi: her zaman dolu. */
    public record Users(long total, long active, long banned, long newThisMonth) {
    }

    /** S6; servis kapalıysa alanlar null. monthlyTransactions: bu ay tarihli kayıt sayısı. */
    public record Budget(Long totalTransactions, Long activeSubscriptions, Long monthlyTransactions) {
    }

    /** S7; servis kapalıysa alanlar null. */
    public record Groups(Long total, Long active, Long totalExpenses) {
    }
}
