package com.cuzdan.budget.dto.response.report;

import java.math.BigDecimal;
import java.util.List;

/**
 * Donut / pie verisi, ApexCharts'ın beklediği biçimde: labels, series ve colors aynı sırada (büyükten küçüğe).
 *
 * @param keys   dilimin kimliği (kategori id, abonelik id, ödeme yöntemi kodu); tıklayınca ilgili listeye gitmek için
 * @param colors #RRGGBB; kaynakta renk yoksa liste boştur, frontend kendi paletini kullanır
 * @param total  dilimlerin toplamı (ortadaki "Toplam" etiketi)
 */
public record PieChartResponse(List<String> keys, List<String> labels, List<BigDecimal> series, List<String> colors,
                               BigDecimal total) {
}
