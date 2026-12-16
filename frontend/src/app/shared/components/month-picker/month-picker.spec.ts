import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { MonthPicker } from './month-picker';

@Component({
  imports: [MonthPicker],
  template: `<app-month-picker [(value)]="period" current="2026-12" />`,
})
class Host {
  readonly period = signal('2026-12');
}

describe('MonthPicker', () => {
  const setup = () => {
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const click = (label: string) => {
      [...el.querySelectorAll<HTMLButtonElement>('button')]
        .find((b) => b.getAttribute('aria-label') === label || b.textContent!.trim() === label)!
        .click();
      fixture.detectChanges();
    };
    const label = () => el.querySelector('[data-testid=month-label]')!.textContent!.trim();
    const hasToday = () => [...el.querySelectorAll('button')].some((b) => b.textContent!.trim() === 'Bu ay');
    return { fixture, click, label, hasToday };
  };

  it('oklar ayı yıl geçişiyle kaydırır; bu aydan uzaklaşınca "Bu ay" çıkar', () => {
    const { fixture, click, label, hasToday } = setup();
    expect(label()).toBe('Aralık 2026');
    expect(hasToday()).toBe(false);

    click('Sonraki ay');
    expect(label()).toBe('Ocak 2027');
    expect(fixture.componentInstance.period()).toBe('2027-01');
    expect(hasToday()).toBe(true);

    click('Önceki ay');
    click('Önceki ay');
    expect(fixture.componentInstance.period()).toBe('2026-11');

    click('Bu ay');
    expect(fixture.componentInstance.period()).toBe('2026-12');
    expect(hasToday()).toBe(false);
  });

  it('ay adı tıklanan yönden kayarak gelir: sonraki sağdan, önceki soldan', () => {
    const { fixture, click } = setup();
    const debug = fixture.debugElement.query(By.directive(MonthPicker));
    // enterClass protected: şablonun animate.enter'a verdiği değeri doğrudan okuyoruz. Sınıfın kendisi DOM'da
    // görülemez: jsdom animasyon oynatmadığı için Angular onu takar takmaz söker.
    const enterClass = () => (debug.componentInstance as unknown as { enterClass: () => string }).enterClass();
    const span = () => fixture.nativeElement.querySelector('[data-testid=month-label] span') as HTMLElement;
    const first = span();
    expect(enterClass()).toBe('');

    click('Sonraki ay');
    // track değeri değişti: eski span gitti, yerine yenisi geldi (animate.enter her ay değişiminde yeniden çalışır)
    expect(span()).not.toBe(first);
    expect(enterClass()).toBe('slide-from-right');

    click('Önceki ay');
    expect(enterClass()).toBe('slide-from-left');
  });
});
