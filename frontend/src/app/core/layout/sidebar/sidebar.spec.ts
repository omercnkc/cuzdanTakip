import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Role } from '../../auth/auth.models';
import { AuthService } from '../../auth/auth.service';
import { NavKind } from '../nav-items';
import { Sidebar } from './sidebar';

describe('Sidebar', () => {
  let fixture: ComponentFixture<Sidebar>;

  function render(kind: NavKind, role: Role): HTMLElement {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    TestBed.inject(AuthService).applySession({
      accessToken: 't',
      expiresIn: 900,
      user: {
        id: 1, email: 'a@b.com', firstName: 'A', lastName: 'B', role, status: 'ACTIVE',
        defaultCurrency: 'TRY', lastLoginAt: null, createdAt: '2026-01-01T00:00:00Z',
      },
    });
    fixture = TestBed.createComponent(Sidebar);
    fixture.componentRef.setInput('kind', kind);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  const links = (el: HTMLElement) =>
    Array.from(el.querySelectorAll<HTMLAnchorElement>('nav a.nav-link')).map((a) => a.getAttribute('href'));
  const footer = (el: HTMLElement) => el.querySelector<HTMLAnchorElement>('.sidebar-footer a');

  it('kullanıcı menüsü: yönetim bağlantısı yok, normal kullanıcıya geçiş bağlantısı gösterilmez', () => {
    const el = render('user', 'USER');
    expect(links(el)).toContain('/expenses');
    expect(links(el).some((href) => href!.startsWith('/admin'))).toBe(false);
    expect(footer(el)).toBeNull();
    expect(el.querySelector('nav')!.getAttribute('aria-label')).toBe('Ana menü');
  });

  it('ADMIN kullanıcı menüsünde "Yönetim paneli" bağlantısını görür', () => {
    const el = render('user', 'ADMIN');
    expect(footer(el)!.getAttribute('href')).toBe('/admin');
    expect(footer(el)!.textContent).toContain('Yönetim paneli');
  });

  it('yönetim menüsü: yalnızca /admin öğeleri, rozet ve kullanıcı paneline dönüş', () => {
    const el = render('admin', 'ADMIN');
    expect(links(el)).toEqual(['/admin/dashboard', '/admin/users', '/admin/categories', '/admin/announcements']);
    expect(el.querySelector('.admin-badge')!.textContent!.trim()).toBe('Yönetim');
    expect(el.querySelector('.brand a')!.getAttribute('href')).toBe('/admin');
    expect(footer(el)!.getAttribute('href')).toBe('/dashboard');
    expect(el.classList).toContain('admin');
    expect(el.querySelector('nav')!.getAttribute('aria-label')).toBe('Yönetim menüsü');
  });
});
