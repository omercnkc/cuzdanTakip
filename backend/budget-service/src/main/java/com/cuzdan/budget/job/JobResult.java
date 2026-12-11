package com.cuzdan.budget.job;

import java.time.LocalDate;
import java.util.Map;

/**
 * Bir job çalışmasının özeti: log satırı ve dev uç noktasının yanıtı.
 *
 * @param date   job'un "bugün" kabul ettiği gün (Europe/Istanbul)
 * @param counts job'a özgü sayılar, ekleme sırasıyla (ör. charged=3, cancelled=1, failed=0)
 */
public record JobResult(String job, LocalDate date, Map<String, Integer> counts, long durationMs) {
}
