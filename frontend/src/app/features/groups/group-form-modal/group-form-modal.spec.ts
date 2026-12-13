import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Group } from '../group.models';
import { GroupFormModal } from './group-form-modal';

describe('GroupFormModal', () => {
  let fixture: ComponentFixture<GroupFormModal>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;
  const fill = (selector: string, value: string) => {
    const input = el().querySelector<HTMLInputElement | HTMLTextAreaElement>(selector)!;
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
    fixture = TestBed.createComponent(GroupFormModal);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('ad zorunlu; yalnızca boşluk da boş sayılır, istek gitmez', () => {
    fill('#group-name', '   ');
    submit();

    http.expectNone('/api/groups');
    expect(errors()).toEqual(['Bu alan boş olamaz']);
  });

  it('kırpılmış ad gönderilir, boş açıklama null; başarıda saved yayınlanır', () => {
    const saved = vi.fn();
    fixture.componentInstance.saved.subscribe(saved);
    fill('#group-name', '  Ev arkadaşları ');
    submit();

    const req = http.expectOne({ method: 'POST', url: '/api/groups' });
    expect(req.request.body).toEqual({ name: 'Ev arkadaşları', description: null });
    req.flush({ id: 9, name: 'Ev arkadaşları', inviteCode: 'ABCD2345' } as Group);
    expect(saved).toHaveBeenCalledWith(expect.objectContaining({ id: 9 }));
  });

  it('sunucu doğrulama hatası alanın altına yazılır', () => {
    fill('#group-name', 'Ev');
    fill('#group-description', 'Kira ve faturalar');
    submit();

    http.expectOne('/api/groups').flush(
      { status: 400, code: 'VALIDATION_ERROR', message: 'Geçersiz', validationErrors: [{ field: 'name', message: 'Grup adı en fazla 100 karakter olabilir' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    fixture.detectChanges();
    expect(errors()).toEqual(['Grup adı en fazla 100 karakter olabilir']);
  });
});
