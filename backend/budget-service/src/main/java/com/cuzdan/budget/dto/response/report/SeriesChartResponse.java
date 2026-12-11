package com.cuzdan.budget.dto.response.report;

import java.util.List;

/**
 * Sütun / çizgi / alan verisi: {@code {categories: [x ekseni], series: [{name, data}]}}. Verisi olmayan x değerleri
 * 0 ile doldurulur; eksen her zaman kesintisizdir.
 */
public record SeriesChartResponse(List<String> categories, List<ChartSeries> series) {
}
