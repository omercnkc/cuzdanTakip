import { formatNumber } from '@angular/common';
import { Pipe, PipeTransform } from '@angular/core';

/**
 * Para formatı: 1234.56 → "1.234,56 ₺" (PROJE_PLANI §14.1).
 * Intl'in tr-TR para biçimi sembolü başa koyduğu ("₺1.234,56") için sayı biçimlendirilip sembol sona eklenir.
 *
 * Kullanım: {{ amount | money }}  ·  {{ amount | money: 'USD' }}  ·  {{ amount | money: 'TRY' : true }} (işaretli: +/−)
 */
const SYMBOLS: Record<string, string> = { TRY: '₺', USD: '$', EUR: '€', GBP: '£' };

@Pipe({ name: 'money' })
export class MoneyPipe implements PipeTransform {
  transform(value: number | string | null | undefined, currency = 'TRY', signed = false): string {
    if (value === null || value === undefined || value === '') {
      return '';
    }
    const amount = typeof value === 'string' ? Number(value) : value;
    if (Number.isNaN(amount)) {
      return '';
    }
    const formatted = formatNumber(Math.abs(amount), 'tr-TR', '1.2-2');
    const sign = amount < 0 ? '−' : signed && amount > 0 ? '+' : '';
    return `${sign}${formatted} ${SYMBOLS[currency] ?? currency}`;
  }
}
