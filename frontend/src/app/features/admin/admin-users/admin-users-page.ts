import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, linkedSignal, signal } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import { Role, UserStatus } from '../../../core/auth/auth.models';
import { AuthService } from '../../../core/auth/auth.service';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { DateRangePicker } from '../../../shared/components/date-range-picker/date-range-picker';
import { FilterPanel } from '../../../shared/components/filter-panel/filter-panel';
import { PagedTable } from '../../../shared/components/paged-table/paged-table';
import { SearchInput } from '../../../shared/components/search-input/search-input';
import { SortHeader } from '../../../shared/components/sort-header/sort-header';
import { DateRange } from '../../../shared/date/date-range';
import { createListQuery, dateField, enumField, stringField } from '../../../shared/list-query/list-query';
import { PageResponse } from '../../../shared/models/page-response.model';
import { AdminUser, ROLE_LABELS, ROLES, STATUS_META, USER_SORTABLE, USER_STATUSES } from '../admin.models';
import { AdminService } from '../admin.service';

/**
 * Kullanıcı yönetimi (plan §14.3 A2, görev 7.6). Liste backend'de süzülür ve sayfalanır (plan §15); filtre, sayfa
 * ve sıralama URL'de tutulur. Engelleme ve rol değişikliği onay penceresinden geçer; kuralları backend uygular
 * (kendini engelleyemez, son aktif admin'in rolü düşürülemez, kapalı hesabın durumu değişmez) ve ihlalde
 * Türkçe mesajı ErrorInterceptor toast olarak gösterir. Kendi satırında işlem düğmeleri hiç gösterilmez.
 */
@Component({
  selector: 'app-admin-users-page',
  imports: [DatePipe, ReactiveFormsModule, FilterPanel, SearchInput, DateRangePicker, PagedTable, SortHeader],
  templateUrl: './admin-users-page.html',
  styles: `
    .avatar { width: 32px; height: 32px; flex-shrink: 0; border-radius: 50%; display: grid; place-items: center;
      background: var(--bs-primary-bg-subtle); color: var(--bs-primary); font-size: .75rem; font-weight: 600; }
    .min-w-0 { min-width: 0; }
  `,
})
export class AdminUsersPage {
  private readonly admin = inject(AdminService);
  private readonly auth = inject(AuthService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly fb = inject(FormBuilder);

  protected readonly roles = ROLES;
  protected readonly statuses = USER_STATUSES;
  protected readonly roleLabels = ROLE_LABELS;
  protected readonly statusMeta = STATUS_META;
  protected readonly currentUserId = computed(() => this.auth.currentUser()?.id ?? null);

  protected readonly query = createListQuery({
    fields: {
      search: stringField(),
      role: enumField<Role>(ROLES),
      status: enumField<UserStatus>(USER_STATUSES),
      registeredFrom: dateField(),
      registeredTo: dateField(),
    },
    sortable: USER_SORTABLE,
    defaultSort: { field: 'createdAt', direction: 'desc' },
  });

  private readonly listResource = rxResource({
    params: () => this.query.toHttpParams(),
    stream: ({ params }) => this.admin.users(params),
  });

  /** Filtre/sayfa değişirken tablo iskelete dönmesin: son başarılı yanıt tutulur. */
  protected readonly page = linkedSignal<PageResponse<AdminUser> | undefined, PageResponse<AdminUser> | null>({
    source: () => (this.listResource.hasValue() ? this.listResource.value() : undefined),
    computation: (value, previous) => value ?? previous?.value ?? null,
  });
  protected readonly loading = this.listResource.isLoading;
  protected readonly loadFailed = computed(() => this.listResource.status() === 'error' && !this.page());

  protected readonly filterForm = this.fb.group({
    search: this.fb.control<string | null>(null),
    role: this.fb.control<Role | null>(null),
    status: this.fb.control<UserStatus | null>(null),
    registered: this.fb.nonNullable.control<DateRange>({ start: null, end: null }),
  });

  /** İşlemi süren satır: düğmeleri kilitlenir (çift tıklama iki istek göndermesin). */
  protected readonly busyId = signal<number | null>(null);

  constructor() {
    // URL → form (açılış, geri/ileri, Temizle); emitEvent:false olmasa form → URL → form döngüsü olurdu
    effect(() => {
      const f = this.query.state().filters;
      this.filterForm.setValue(
        { search: f.search, role: f.role, status: f.status, registered: { start: f.registeredFrom, end: f.registeredTo } },
        { emitEvent: false },
      );
    });
    // Form → URL (sayfa 0'a döner)
    this.filterForm.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => {
      const v = this.filterForm.getRawValue();
      this.query.patch({
        search: v.search,
        role: v.role,
        status: v.status,
        registeredFrom: v.registered.start,
        registeredTo: v.registered.end,
      });
    });
    // Son sayfanın ötesi (elle yazılmış ?page=) → son sayfa
    effect(() => {
      const p = this.page();
      if (p && p.content.length === 0 && p.totalElements > 0 && p.page >= p.totalPages) {
        this.query.setPage(p.totalPages - 1);
      }
    });
  }

  protected initials(user: AdminUser): string {
    return `${user.firstName.charAt(0)}${user.lastName.charAt(0)}`.toLocaleUpperCase('tr-TR');
  }

  protected retry(): void {
    this.listResource.reload();
  }

  protected async toggleBan(user: AdminUser): Promise<void> {
    const ban = user.status === 'ACTIVE';
    const name = `${user.firstName} ${user.lastName}`;
    const ok = await this.confirm.ask(
      ban
        ? {
            title: 'Kullanıcı engellensin mi?',
            message:
              `${name} (${user.email}) engellenecek. Açık oturumları hemen kapanır ve tekrar giriş yapamaz. ` +
              'Verileri silinmez; engeli istediğiniz zaman kaldırabilirsiniz.',
            confirmText: 'Engelle',
            danger: true,
          }
        : {
            title: 'Engel kaldırılsın mı?',
            message: `${name} (${user.email}) yeniden giriş yapabilecek.`,
            confirmText: 'Engeli kaldır',
          },
    );
    if (ok) {
      this.run(user, this.admin.changeStatus(user.id, ban ? 'BANNED' : 'ACTIVE'),
        ban ? `${name} engellendi` : `${name} için engel kaldırıldı`);
    }
  }

  protected async toggleRole(user: AdminUser): Promise<void> {
    const promote = user.role === 'USER';
    const name = `${user.firstName} ${user.lastName}`;
    const ok = await this.confirm.ask(
      promote
        ? {
            title: 'Yönetici yapılsın mı?',
            message:
              `${name} yönetim paneline erişebilecek: kullanıcıları engelleyebilir, rolleri değiştirebilir, ` +
              'sistem kategorilerini düzenleyebilir ve herkese duyuru gönderebilir. Değişiklik bir sonraki oturum ' +
              'yenilemesinde (en geç 15 dk) geçerli olur.',
            confirmText: 'Yönetici yap',
            danger: true,
          }
        : {
            title: 'Yönetici yetkisi kaldırılsın mı?',
            message: `${name} normal kullanıcı olacak ve yönetim paneline erişemeyecek (en geç 15 dk içinde).`,
            confirmText: 'Yetkiyi kaldır',
            danger: true,
          },
    );
    if (ok) {
      this.run(user, this.admin.changeRole(user.id, promote ? 'ADMIN' : 'USER'),
        promote ? `${name} artık yönetici` : `${name} artık normal kullanıcı`);
    }
  }

  /** Hata mesajını ErrorInterceptor gösterir (ör. LAST_ADMIN); burada yalnızca kilit açılır. */
  private run(user: AdminUser, call: Observable<AdminUser>, success: string): void {
    this.busyId.set(user.id);
    call.subscribe({
      next: () => {
        this.busyId.set(null);
        this.toast.success(success);
        this.listResource.reload();
      },
      error: () => this.busyId.set(null),
    });
  }
}
