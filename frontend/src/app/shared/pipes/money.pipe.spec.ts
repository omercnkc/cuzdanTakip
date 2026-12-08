import { registerLocaleData } from '@angular/common';
import localeTr from '@angular/common/locales/tr';
import { MoneyPipe } from './money.pipe';

describe('MoneyPipe', () => {
  registerLocaleData(localeTr);
  const pipe = new MoneyPipe();

  it('binlik nokta, ondalık virgül ve sonda ₺ kullanır', () => {
    expect(pipe.transform(1234.56)).toBe('1.234,56 ₺');
  });

  it('her zaman 2 ondalık gösterir', () => {
    expect(pipe.transform(5)).toBe('5,00 ₺');
    expect(pipe.transform('1000000')).toBe('1.000.000,00 ₺');
  });

  it('negatif ve işaretli değerler', () => {
    expect(pipe.transform(-250.5)).toBe('−250,50 ₺');
    expect(pipe.transform(250.5, 'TRY', true)).toBe('+250,50 ₺');
  });

  it('boş değerlerde boş metin döner', () => {
    expect(pipe.transform(null)).toBe('');
    expect(pipe.transform(undefined)).toBe('');
    expect(pipe.transform('abc')).toBe('');
  });
});
