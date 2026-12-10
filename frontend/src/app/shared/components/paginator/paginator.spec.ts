import { registerLocaleData } from '@angular/common';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { GAP, Paginator, visiblePages } from './paginator';

describe('visiblePages', () => {
  it('7 ve daha az sayfada hepsini gösterir', () => {
    expect(visiblePages(0, 1)).toEqual([0]);
    expect(visiblePages(3, 7)).toEqual([0, 1, 2, 3, 4, 5, 6]);
  });

  it('ortadaki sayfada iki yanı boşlukla kısaltır', () => {
    expect(visiblePages(5, 10)).toEqual([0, GAP, 4, 5, 6, GAP, 9]);
  });

  it('başta ve sonda tek boşluk bırakır', () => {
    expect(visiblePages(0, 10)).toEqual([0, 1, 2, 3, 4, GAP, 9]);
    expect(visiblePages(9, 10)).toEqual([0, GAP, 5, 6, 7, 8, 9]);
  });
});

describe('Paginator', () => {
  let fixture: ComponentFixture<Paginator>;
  const el = () => fixture.nativeElement as HTMLElement;

  const render = (page: number, totalElements: number, size = 20) => {
    fixture.componentRef.setInput('page', page);
    fixture.componentRef.setInput('size', size);
    fixture.componentRef.setInput('totalElements', totalElements);
    fixture.componentRef.setInput('totalPages', Math.ceil(totalElements / size));
    fixture.detectChanges();
  };

  beforeEach(() => {
    registerLocaleData(localeTr);
    TestBed.configureTestingModule({ providers: [{ provide: LOCALE_ID, useValue: 'tr-TR' }] });
    fixture = TestBed.createComponent(Paginator);
  });

  it('kayıt aralığını 1 tabanlı ve Türkçe sayı biçimiyle gösterir', () => {
    render(1, 1370);
    expect(el().textContent).toContain('21–40 / 1.370 kayıt');
  });

  it('son sayfada aralık toplamla sınırlanır, sonraki düğmesi pasif', () => {
    render(6, 137);
    expect(el().textContent).toContain('121–137 / 137 kayıt');
    expect(el().querySelector<HTMLButtonElement>('[aria-label="Sonraki sayfa"]')!.disabled).toBe(true);
  });

  it('tek sayfada sayfa düğmeleri gösterilmez', () => {
    render(0, 5);
    expect(el().querySelector('.pagination')).toBeNull();
  });

  it('düğmeler 0 tabanlı sayfa numarası bildirir; mevcut sayfaya tıklama bildirilmez', () => {
    render(0, 100);
    const pages: number[] = [];
    fixture.componentInstance.pageChange.subscribe((p) => pages.push(p));

    const buttons = [...el().querySelectorAll<HTMLButtonElement>('.page-link')];
    buttons.find((b) => b.textContent!.trim() === '3')!.click();
    buttons.find((b) => b.textContent!.trim() === '1')!.click();
    el().querySelector<HTMLButtonElement>('[aria-label="Sonraki sayfa"]')!.click();

    expect(pages).toEqual([2, 1]);
  });

  it('sayfa boyutu seçimini bildirir', () => {
    render(0, 100);
    const sizes: number[] = [];
    fixture.componentInstance.sizeChange.subscribe((s) => sizes.push(s));

    const select = el().querySelector<HTMLSelectElement>('select')!;
    select.value = '50';
    select.dispatchEvent(new Event('change'));

    expect(sizes).toEqual([50]);
  });
});
