import { registerLocaleData } from '@angular/common';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { GroupBalanceSummary } from './dashboard.models';
import { GroupSummaryCard } from './group-summary-card';

registerLocaleData(localeTr);

describe('GroupSummaryCard', () => {
  let fixture: ComponentFixture<GroupSummaryCard>;
  const el = () => fixture.nativeElement as HTMLElement;
  const render = (summary: GroupBalanceSummary | null | undefined) => {
    fixture.componentRef.setInput('summary', summary);
    fixture.detectChanges();
  };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), { provide: LOCALE_ID, useValue: 'tr-TR' }] });
    fixture = TestBed.createComponent(GroupSummaryCard);
  });

  it('yükleniyor: iskelet', () => {
    render(undefined);
    expect(el().querySelector('.placeholder')).not.toBeNull();
  });

  it('grup yok: gruplara davet', () => {
    render({ totalOwed: 0, totalReceivable: 0, groupCount: 0 });
    expect(el().querySelector('[data-testid=group-empty] a')!.getAttribute('href')).toBe('/groups');
  });

  it('net kuruş bazında: 0.3 − 0.1 − 0.2 artığı "+0,00" değil "0,00"', () => {
    render({ totalOwed: 0.3, totalReceivable: 0.1 + 0.2, groupCount: 2 });
    const net = el().querySelector('[data-testid=group-net]')!;
    expect(net.textContent!.trim()).toBe('0,00 ₺');
    expect(net.classList).not.toContain('text-income');
    expect(el().textContent).toContain('Bakiyeler sekmesinden ödeyebilirsin');
  });

  it('borçsuzsa ödeme ipucu yok', () => {
    render({ totalOwed: 0, totalReceivable: 80, groupCount: 1 });
    expect(el().textContent).not.toContain('ödeyebilirsin');
    expect(el().querySelector('[data-testid=group-owed]')!.classList).not.toContain('text-expense');
  });
});
