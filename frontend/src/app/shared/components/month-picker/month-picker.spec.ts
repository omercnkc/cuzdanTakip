import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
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
});
