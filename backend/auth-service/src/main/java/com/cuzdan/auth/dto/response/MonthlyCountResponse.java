package com.cuzdan.auth.dto.response;

/**
 * Aylık kayıt grafiğinin bir noktası.
 *
 * @param month "2026-12" (Europe/Istanbul takvimi)
 * @param count o ay kayıt olan kullanıcı sayısı; kayıt olmayan aylar 0
 */
public record MonthlyCountResponse(String month, long count) {
}
