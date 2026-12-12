package com.cuzdan.group.dto.response.report;

import java.util.List;

/** Sütun / çizgi verisi: {@code {categories: [x ekseni], series: [{name, data}]}} (budget-service ile aynı biçim). */
public record SeriesChartResponse(List<String> categories, List<ChartSeries> series) {
}
