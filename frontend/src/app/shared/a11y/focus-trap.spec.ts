import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FocusTrap } from './focus-trap';

@Component({
  imports: [FocusTrap],
  template: `
    <button id="opener" type="button">Aç</button>
    @if (open()) {
      <div role="dialog" aria-modal="true" appFocusTrap>
        <input id="first" />
        <button id="disabled" type="button" disabled>Pasif</button>
        <button id="last" type="button">Kaydet</button>
      </div>
    }
  `,
})
class Host {
  readonly open = signal(false);
}

describe('FocusTrap', () => {
  const setup = () => {
    const fixture = TestBed.createComponent(Host);
    document.body.appendChild(fixture.nativeElement); // focus() ancak belgeye bağlı öğede çalışır
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const byId = (id: string) => el.querySelector<HTMLElement>('#' + id)!;
    const tab = (shift = false) => {
      const event = new KeyboardEvent('keydown', { key: 'Tab', shiftKey: shift, bubbles: true, cancelable: true });
      document.activeElement!.dispatchEvent(event);
      return event;
    };
    // jsdom yerleşim yapmaz: offsetParent hep null; görünürlük filtresi için gerçek tarayıcıdaki gibi davransın
    Object.defineProperty(HTMLElement.prototype, 'offsetParent', { configurable: true, get() { return this.parentElement; } });
    return { fixture, byId, tab };
  };

  afterEach(() => {
    delete (HTMLElement.prototype as { offsetParent?: unknown }).offsetParent;
  });

  it('Tab son öğeden ilk öğeye, Shift+Tab ilk öğeden son öğeye sarar (pasif buton atlanır)', () => {
    const { fixture, byId, tab } = setup();
    byId('opener').focus();
    fixture.componentInstance.open.set(true);
    fixture.detectChanges();

    byId('last').focus();
    expect(tab().defaultPrevented).toBe(true);
    expect(document.activeElement).toBe(byId('first'));

    expect(tab(true).defaultPrevented).toBe(true);
    expect(document.activeElement).toBe(byId('last'));
  });

  it('ortadaki öğede Tab tarayıcıya bırakılır', () => {
    const { fixture, byId, tab } = setup();
    fixture.componentInstance.open.set(true);
    fixture.detectChanges();

    byId('first').focus();
    expect(tab().defaultPrevented).toBe(false);
  });

  it('pencere kapanınca odak açan butona geri döner', () => {
    const { fixture, byId } = setup();
    byId('opener').focus();
    fixture.componentInstance.open.set(true);
    fixture.detectChanges();
    byId('first').focus();

    fixture.componentInstance.open.set(false);
    fixture.detectChanges();
    expect(document.activeElement).toBe(byId('opener'));
  });
});
