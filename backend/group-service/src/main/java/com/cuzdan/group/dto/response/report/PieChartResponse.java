package com.cuzdan.group.dto.response.report;

import java.math.BigDecimal;
import java.util.List;

/**
 * Donut / pie verisi (budget-service ile aynı biçim): keys, labels, series ve colors aynı sırada, büyükten küçüğe.
 *
 * @param keys  dilimin kimliği (kategori kodu: FOOD, RENT, ...); tıklayınca listeyi o kategoriyle filtrelemek için
 * @param total dilimlerin toplamı (ortadaki "Toplam" etiketi)
 */
public record PieChartResponse(List<String> keys, List<String> labels, List<BigDecimal> series, List<String> colors,
                               BigDecimal total) {
}
