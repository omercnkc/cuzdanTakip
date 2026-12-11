package com.cuzdan.budget.dto.response.report;

import java.math.BigDecimal;
import java.util.List;

/**
 * ApexCharts serisi: {@code {name: "Gider", data: [..]}}. data, yanıttaki categories ile aynı sırada ve uzunluktadır.
 * Henüz gelmemiş günler null olabilir (grafikte boşluk; 0 harcama gibi görünmez).
 */
public record ChartSeries(String name, List<BigDecimal> data) {
}
