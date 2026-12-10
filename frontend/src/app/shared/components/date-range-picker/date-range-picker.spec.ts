import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { DateRange, TODAY } from '../../date/date-range';
import { DateRangePicker } from './date-range-picker';

@Component({
  imports: [ReactiveFormsModule, DateRangePicker],
  template: `<app-date-range-picker [formControl]="control" />`,
})
class Host {
  readonly control = new FormControl<DateRange>({ start: null, end: null }, { nonNullable: true });
}

describe('DateRangePicker', () => {
  let fixture: ComponentFixture<Host>;
  let changes: DateRange[];

  const el = () => fixture.nativeElement as HTMLElement;
  const inputs = () => el().querySelectorAll<HTMLInputElement>('input[type=date]');
  const type = (index: number, value: string) => {
    inputs()[index].value = value;
    inputs()[index].dispatchEvent(new Event('change'));
    fixture.detectChanges();
  };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [{ provide: TODAY, useValue: () => new Date(2026, 11, 10) }] });
    fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    changes = [];
    fixture.componentInstance.control.valueChanges.subscribe((v) => changes.push(v));
  });

  it('hazır aralık seçilince form değeri güncellenir ve düğme aktif görünür', () => {
    const button = [...el().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent!.includes('Geçen ay'))!;
    button.click();
    fixture.detectChanges();

    expect(changes).toEqual([{ start: '2026-11-01', end: '2026-11-30' }]);
    expect(button.getAttribute('aria-pressed')).toBe('true');
    expect(inputs()[0].value).toBe('2026-11-01');
  });

  it('formdan gelen değeri gösterir', () => {
    fixture.componentInstance.control.setValue({ start: '2026-12-01', end: '2026-12-31' });
    fixture.detectChanges();

    expect(inputs()[0].value).toBe('2026-12-01');
    expect(inputs()[1].value).toBe('2026-12-31');
    expect(el().querySelector('[aria-pressed="true"]')!.textContent).toContain('Bu ay');
  });

  it('geçersiz aralık forma yazılmaz, hata gösterilir; düzeltilince yazılır', () => {
    type(0, '2026-12-20');
    type(1, '2026-12-01');

    expect(el().querySelector('[role=alert]')!.textContent).toContain('Başlangıç tarihi bitiş tarihinden sonra olamaz');
    expect(changes).toEqual([{ start: '2026-12-20', end: null }]);

    type(1, '2026-12-31');

    expect(el().querySelector('[role=alert]')).toBeNull();
    expect(changes.at(-1)).toEqual({ start: '2026-12-20', end: '2026-12-31' });
  });

  it('tarih silinince uç boş olur', () => {
    fixture.componentInstance.control.setValue({ start: '2026-12-01', end: '2026-12-31' });
    fixture.detectChanges();

    type(0, '');

    expect(changes.at(-1)).toEqual({ start: null, end: '2026-12-31' });
  });
});
