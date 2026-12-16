import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Ripple } from './ripple.directive';

@Component({
  imports: [Ripple],
  template: `<button type="button" appRipple>Gelir ekle</button>`,
})
class Host {}

describe('Ripple', () => {
  const setup = (reduced = false) => {
    // jsdom'da matchMedia yok: "hareketi azalt" tercihini taklit eden bir sürüm koyuyoruz
    Object.defineProperty(window, 'matchMedia', {
      configurable: true,
      writable: true,
      value: vi.fn().mockReturnValue({ matches: reduced } as MediaQueryList),
    });
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const button = (fixture.nativeElement as HTMLElement).querySelector('button')!;
    // jsdom yerleşim hesaplamaz: düğmeye 100×40 px'lik bir kutu verelim
    vi.spyOn(button, 'getBoundingClientRect').mockReturnValue({ left: 10, top: 20, width: 100, height: 40 } as DOMRect);
    const press = (x: number, y: number) =>
      button.dispatchEvent(Object.assign(new Event('pointerdown'), { clientX: x, clientY: y }));
    const waves = () => button.querySelectorAll<HTMLElement>('.ripple-wave');
    return { button, press, waves };
  };

  afterEach(() => {
    vi.restoreAllMocks();
    delete (window as { matchMedia?: unknown }).matchMedia;
  });

  it('host düğmeye ripple-host sınıfını ekler', () => {
    expect(setup().button.classList).toContain('ripple-host');
  });

  // Tarayıcı (ve jsdom) px değerlerini kısaltır; konumlar yaklaşık (2 basamak) karşılaştırılır.
  it('tıklanan noktada ortalanmış bir dalga ekler, animasyon bitince siler', () => {
    const { press, waves } = setup();
    press(30, 40); // düğme içinde (20, 20)

    expect(waves()).toHaveLength(1);
    const wave = waves()[0];
    const size = Math.hypot(100, 40) * 2;
    expect(parseFloat(wave.style.width)).toBeCloseTo(size, 2);
    expect(parseFloat(wave.style.left)).toBeCloseTo(20 - size / 2, 2);
    expect(parseFloat(wave.style.top)).toBeCloseTo(20 - size / 2, 2);

    wave.dispatchEvent(new Event('animationend'));
    expect(waves()).toHaveLength(0);
  });

  it('koordinatsız (klavye) tetiklemede dalga ortadan çıkar', () => {
    const { press, waves } = setup();
    press(0, 0);
    const size = Math.hypot(100, 40) * 2;
    expect(parseFloat(waves()[0].style.left)).toBeCloseTo(50 - size / 2, 2);
  });

  it('"hareketi azalt" açıksa dalga üretmez', () => {
    const { press, waves } = setup(true);
    press(30, 40);
    expect(waves()).toHaveLength(0);
  });
});
