import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { onChange } from './on-change';

describe('onChange', () => {
  it('ilk değeri atlar, sonraki her değişiklikte bir kez çağırır', () => {
    const source = signal(5);
    const calls: number[] = [];
    TestBed.runInInjectionContext(() => onChange(source, (v) => calls.push(v)));

    TestBed.tick();
    expect(calls).toEqual([]);

    source.set(6);
    TestBed.tick();
    expect(calls).toEqual([6]);

    // Aynı turda iki değişiklik tek çağrıya iner (effect son değeri görür)
    source.set(7);
    source.set(8);
    TestBed.tick();
    expect(calls).toEqual([6, 8]);

    // Değer değişmezse çağrılmaz
    TestBed.tick();
    expect(calls).toEqual([6, 8]);
  });

  it('fn içinde okunan signal bağımlılık olmaz', () => {
    const source = signal(0);
    const other = signal('a');
    const fn = vi.fn(() => other());
    TestBed.runInInjectionContext(() => onChange(source, fn));
    TestBed.tick();

    source.set(1);
    TestBed.tick();
    expect(fn).toHaveBeenCalledTimes(1);

    other.set('b');
    TestBed.tick();
    expect(fn).toHaveBeenCalledTimes(1);
  });

  it('effect yok edilince (sahibi yok olunca) durur', () => {
    const source = signal(0);
    const fn = vi.fn();
    const ref = TestBed.runInInjectionContext(() => onChange(source, fn));
    TestBed.tick();
    ref.destroy();
    source.set(1);
    TestBed.tick();
    expect(fn).not.toHaveBeenCalled();
  });
});
