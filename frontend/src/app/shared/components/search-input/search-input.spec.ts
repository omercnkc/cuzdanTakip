import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { SEARCH_DEBOUNCE_MS, SearchInput } from './search-input';

@Component({
  imports: [ReactiveFormsModule, SearchInput],
  template: `<app-search-input [formControl]="control" placeholder="Açıklamada ara" />`,
})
class Host {
  readonly control = new FormControl<string | null>(null);
}

describe('SearchInput', () => {
  let fixture: ComponentFixture<Host>;
  let changes: (string | null)[];

  const input = () => (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('input')!;
  const typeText = (value: string) => {
    input().value = value;
    input().dispatchEvent(new Event('input'));
    fixture.detectChanges();
  };

  beforeEach(() => {
    vi.useFakeTimers();
    fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    changes = [];
    fixture.componentInstance.control.valueChanges.subscribe((v) => changes.push(v));
  });

  afterEach(() => vi.useRealTimers());

  it('yazma 400 ms durunca tek değer bildirir', () => {
    for (const text of ['m', 'ma', 'mar', 'mark', 'marke', 'market']) {
      typeText(text);
      vi.advanceTimersByTime(100);
    }
    expect(changes).toEqual([]);

    vi.advanceTimersByTime(SEARCH_DEBOUNCE_MS);
    expect(changes).toEqual(['market']);
  });

  it('Enter beklemeden uygular ve süre dolunca tekrar bildirmez', () => {
    typeText('fatura');
    input().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    expect(changes).toEqual(['fatura']);

    vi.advanceTimersByTime(SEARCH_DEBOUNCE_MS);
    expect(changes).toEqual(['fatura']);
  });

  it('boşlukları kırpar; aynı değeri tekrar bildirmez; boş metin null olur', () => {
    typeText('  kira ');
    vi.advanceTimersByTime(SEARCH_DEBOUNCE_MS);
    typeText('kira');
    vi.advanceTimersByTime(SEARCH_DEBOUNCE_MS);
    typeText('   ');
    vi.advanceTimersByTime(SEARCH_DEBOUNCE_MS);

    expect(changes).toEqual(['kira', null]);
  });

  it('temizle düğmesi hemen null bildirir', () => {
    fixture.componentInstance.control.setValue('market');
    fixture.detectChanges();
    changes = [];

    (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('[aria-label="Aramayı temizle"]')!.click();
    fixture.detectChanges();

    expect(changes).toEqual([null]);
    expect(input().value).toBe('');
  });

  it('dışarıdan yazılan değer (URL den geri yükleme) tekrar bildirilmez', () => {
    fixture.componentInstance.control.setValue('market', { emitEvent: false });
    fixture.detectChanges();

    expect(input().value).toBe('market');
    input().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    expect(changes).toEqual([]);
  });
});
