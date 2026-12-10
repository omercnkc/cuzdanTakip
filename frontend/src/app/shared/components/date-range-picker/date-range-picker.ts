import { Component, computed, forwardRef, inject, input, signal } from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { DateRange, dateRangeError, dateRangePresets, EMPTY_RANGE, TODAY } from '../../date/date-range';

let nextId = 0;

/**
 * Tarih aralığı seçici: iki tarih kutusu + hazır aralıklar (Bu ay, Geçen ay, Son 30 gün, Bu yıl).
 * Reactive Forms ile kullanılır; değer {@link DateRange}.
 *
 * Geçersiz aralık (başlangıç > bitiş ya da 2 yıldan uzun) formun değerine YAZILMAZ, altında hata gösterilir:
 * böylece liste ekranı backend'e 400 alacağı bir istek atmaz. Düzeltilince değer yazılır.
 *
 *   <app-date-range-picker formControlName="dateRange" />
 */
@Component({
  selector: 'app-date-range-picker',
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => DateRangePicker), multi: true }],
  template: `
    <div class="d-flex flex-wrap align-items-center gap-2">
      <div class="input-group input-group-sm flex-nowrap w-auto">
        <input type="date" class="form-control" [id]="id + '-start'" [attr.aria-label]="label() + ' başlangıç'"
               [class.is-invalid]="error()" [value]="start() ?? ''" [max]="end() ?? null" [disabled]="disabled()"
               (change)="setStart($event)" (blur)="onTouched()" />
        <span class="input-group-text">–</span>
        <input type="date" class="form-control" [attr.aria-label]="label() + ' bitiş'"
               [class.is-invalid]="error()" [value]="end() ?? ''" [min]="start() ?? null" [disabled]="disabled()"
               (change)="setEnd($event)" (blur)="onTouched()" />
      </div>
      <div class="btn-group btn-group-sm flex-wrap" role="group" aria-label="Hazır tarih aralıkları">
        @for (preset of presets; track preset.id) {
          <button type="button" class="btn btn-outline-secondary" [class.active]="activePreset() === preset.id"
                  [attr.aria-pressed]="activePreset() === preset.id" [disabled]="disabled()"
                  (click)="apply(preset.range)">{{ preset.label }}</button>
        }
      </div>
    </div>
    @if (error(); as message) {
      <div class="invalid-feedback d-block" role="alert">{{ message }}</div>
    }
  `,
})
export class DateRangePicker implements ControlValueAccessor {
  readonly label = input('Tarih');

  protected readonly id = `date-range-${nextId++}`;
  protected readonly presets = dateRangePresets(inject(TODAY)());
  protected readonly start = signal<string | null>(null);
  protected readonly end = signal<string | null>(null);
  protected readonly disabled = signal(false);

  protected readonly error = computed(() => dateRangeError({ start: this.start(), end: this.end() }));
  protected readonly activePreset = computed(
    () => this.presets.find((p) => p.range.start === this.start() && p.range.end === this.end())?.id ?? null,
  );

  private onChange: (value: DateRange) => void = () => {};
  protected onTouched: () => void = () => {};

  writeValue(value: DateRange | null): void {
    const range = value ?? EMPTY_RANGE;
    this.start.set(range.start || null);
    this.end.set(range.end || null);
  }

  registerOnChange(fn: (value: DateRange) => void): void {
    this.onChange = fn;
  }

  registerOnTouched(fn: () => void): void {
    this.onTouched = fn;
  }

  setDisabledState(disabled: boolean): void {
    this.disabled.set(disabled);
  }

  protected setStart(event: Event): void {
    this.start.set((event.target as HTMLInputElement).value || null);
    this.emit();
  }

  protected setEnd(event: Event): void {
    this.end.set((event.target as HTMLInputElement).value || null);
    this.emit();
  }

  protected apply(range: DateRange): void {
    this.start.set(range.start);
    this.end.set(range.end);
    this.emit();
    this.onTouched();
  }

  private emit(): void {
    if (!this.error()) {
      this.onChange({ start: this.start(), end: this.end() });
    }
  }
}
