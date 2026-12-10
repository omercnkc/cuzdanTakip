import { Component, DestroyRef, forwardRef, inject, input, signal } from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';

/** Yazmayı bıraktıktan sonra aramanın başlaması için beklenen süre (plan §15). */
export const SEARCH_DEBOUNCE_MS = 400;

/**
 * Arama kutusu: her tuşta değil, yazma 400 ms durduktan sonra form değerini günceller; böylece
 * "market" yazarken 6 yerine 1 istek gider. Enter ve temizle (×) beklemeden uygulanır.
 * Baştaki/sondaki boşluklar atılır; değişmeyen değer tekrar yazılmaz.
 *
 *   <app-search-input formControlName="q" placeholder="Açıklamada ara" />
 */
@Component({
  selector: 'app-search-input',
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => SearchInput), multi: true }],
  template: `
    <div class="input-group input-group-sm">
      <span class="input-group-text"><i class="bi bi-search" aria-hidden="true"></i></span>
      <input type="search" class="form-control" [placeholder]="placeholder()" [attr.aria-label]="placeholder()"
             [attr.maxlength]="maxLength()" [value]="text()" [disabled]="disabled()"
             (input)="onInput($event)" (keydown.enter)="flush(); $event.preventDefault()" (blur)="onTouched()" />
      @if (text()) {
        <button type="button" class="btn btn-outline-secondary" aria-label="Aramayı temizle" [disabled]="disabled()"
                (click)="clearText()"><i class="bi bi-x-lg" aria-hidden="true"></i></button>
      }
    </div>
  `,
})
export class SearchInput implements ControlValueAccessor {
  readonly placeholder = input('Ara');
  readonly maxLength = input(100);

  protected readonly text = signal('');
  protected readonly disabled = signal(false);

  private timer: ReturnType<typeof setTimeout> | undefined;
  private lastEmitted: string | null = null;
  private onChange: (value: string | null) => void = () => {};
  protected onTouched: () => void = () => {};

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
  }

  writeValue(value: string | null): void {
    clearTimeout(this.timer);
    this.text.set(value ?? '');
    this.lastEmitted = value?.trim() || null;
  }

  registerOnChange(fn: (value: string | null) => void): void {
    this.onChange = fn;
  }

  registerOnTouched(fn: () => void): void {
    this.onTouched = fn;
  }

  setDisabledState(disabled: boolean): void {
    this.disabled.set(disabled);
  }

  protected onInput(event: Event): void {
    this.text.set((event.target as HTMLInputElement).value);
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.flush(), SEARCH_DEBOUNCE_MS);
  }

  protected clearText(): void {
    this.text.set('');
    this.flush();
  }

  /** Bekleyen değeri hemen uygular. */
  protected flush(): void {
    clearTimeout(this.timer);
    const value = this.text().trim() || null;
    if (value !== this.lastEmitted) {
      this.lastEmitted = value;
      this.onChange(value);
    }
  }
}
