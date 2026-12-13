import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Group } from '../group.models';
import { JoinGroupModal } from './join-group-modal';

describe('JoinGroupModal', () => {
  let fixture: ComponentFixture<JoinGroupModal>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;
  const type = (value: string) => {
    const input = el().querySelector<HTMLInputElement>('#invite-code')!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  };
  const submit = () => {
    el().querySelector('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  };
  const errors = () => [...el().querySelectorAll('.invalid-feedback')].map((e) => e.textContent!.trim());

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(JoinGroupModal);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('küçük harf, boşluk ve tire normalize edilip gönderilir; başarıda joined yayınlanır', () => {
    const joined = vi.fn();
    fixture.componentInstance.joined.subscribe(joined);
    type(' abcd-2345 ');
    submit();

    const req = http.expectOne({ method: 'POST', url: '/api/groups/join' });
    expect(req.request.body).toEqual({ inviteCode: 'ABCD2345' });
    req.flush({ id: 3, name: 'Tatil' } as Group);
    expect(joined).toHaveBeenCalledWith(expect.objectContaining({ id: 3 }));
  });

  it('kısa ya da alfabe dışı kod istemcide reddedilir', () => {
    type('ABC1');
    submit();

    http.expectNone('/api/groups/join');
    expect(errors()[0]).toContain('8 karakter');
  });

  it.each([
    ['INVITE_CODE_INVALID', 404, 'Davet kodu geçersiz'],
    ['GROUP_ALREADY_MEMBER', 409, 'Bu kişi zaten grubun üyesi'],
    ['GROUP_ARCHIVED', 409, 'Grup arşivlenmiş; değişiklik yapılamaz'],
  ])('%s kod alanının altında gösterilir', (code, status, message) => {
    type('ABCD2345');
    submit();

    http.expectOne('/api/groups/join').flush({ status, code, message }, { status, statusText: 'Error' });
    fixture.detectChanges();
    expect(errors()).toEqual([message]);
    expect(el().querySelector('.alert-danger')).toBeNull();
  });
});
