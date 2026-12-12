import { dateRangeError } from '../../shared/date/date-range';
import { periodRange, toPeriod } from '../../shared/date/month';
import { TransactionType } from '../transactions/transaction.models';

/** 12 aylık trendin seçenekleri (backend en fazla 24 kabul eder). */
export const TREND_MONTHS = [6, 12, 24] as const;
export type TrendMonths = (typeof TREND_MONTHS)[number];
export const DEFAULT_TREND_MONTHS: TrendMonths = 12;

/** Raporlar ekranının URL'deki ham parametreleri (?startDate=&endDate=&type=&months=). */
export interface ReportQueryParams {
  startDate?: string;
  endDate?: string;
  type?: string;
  months?: string;
}

/** Doğrulanmış filtre: her alan dolu ve backend'in kabul edeceği değerde. */
export interface ReportFilter {
  startDate: string;
  endDate: string;
  type: TransactionType;
  months: TrendMonths;
  /** Ay bazlı grafikler (günlük harcama, bütçe vs gerçekleşen) için aralığın bitiş ayı. */
  period: string;
  /** URL'de varsayılandan farklı bir aralık var mı (sıfırla düğmesi için). */
  customRange: boolean;
}

const ISO_DATE = /^\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$/;

/**
 * URL parametrelerini doğrular; bozuk ya da eksik olan varsayılana düşer (elle değiştirilmiş link 400 üretmez):
 * aralık bu ay, tür gider, trend 12 ay. Aralık backend kurallarına (başlangıç ≤ bitiş, en fazla 2 yıl) uymalı.
 */
export function resolveReportFilter(params: ReportQueryParams, today: Date): ReportFilter {
  const { startDate, endDate } = params;
  const validRange =
    !!startDate && !!endDate && ISO_DATE.test(startDate) && ISO_DATE.test(endDate) &&
    dateRangeError({ start: startDate, end: endDate }) === null;
  const range = validRange ? { startDate, endDate } : periodRange(toPeriod(today));

  const months = TREND_MONTHS.find((m) => String(m) === params.months) ?? DEFAULT_TREND_MONTHS;

  return {
    ...range,
    type: params.type === 'INCOME' ? 'INCOME' : 'EXPENSE',
    months,
    period: range.endDate.slice(0, 7),
    customRange: validRange,
  };
}
