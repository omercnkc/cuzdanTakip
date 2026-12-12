package com.cuzdan.group.dto.response.report;

import java.math.BigDecimal;
import java.util.List;

/**
 * ApexCharts serisi: {@code {name: "Ödediği", data: [..]}}; data, yanıttaki categories ile aynı sırada ve uzunlukta.
 * budget-service'teki aynı adlı record ile aynı JSON biçimi: frontend iki servisin grafiklerini aynı bileşenle çizer.
 */
public record ChartSeries(String name, List<BigDecimal> data) {
}
