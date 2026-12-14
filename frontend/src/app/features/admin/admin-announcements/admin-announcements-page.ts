import { DatePipe } from '@angular/common';
import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { rxResource, toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { PagedTable } from '../../../shared/components/paged-table/paged-table';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { notBlank } from '../../../shared/forms/validators';
import { createListQuery } from '../../../shared/list-query/list-query';
import { PageResponse } from '../../../shared/models/page-response.model';
import { ANNOUNCEMENT_MESSAGE_MAX, ANNOUNCEMENT_TITLE_MAX, Announcement } from '../admin.models';
import { AdminService } from '../admin.service';

/**
 * Duyurular (plan §14.3 A4, görev 7.6): oluşturma formu + geçmiş. Yayınlanan duyuru auth-service'te kaydedilir ve
 * admin.announcement.created olayıyla notification-service'e gider; o da tüm aktif kullanıcılara SYSTEM bildirimi
 * yazar (dağıtım birkaç saniye sürebilir). Herkese gittiği ve geri alınamadığı için yayından önce onay istenir.
 */
@Component({
  selector: 'app-admin-announcements-page',
  imports: [DatePipe, ReactiveFormsModule, FieldError, PagedTable],
  templateUrl: './admin-announcements-page.html',
  styles: `
    .message { white-space: pre-line; overflow-wrap: anywhere; }
  `,
})
export class AdminAnnouncementsPage {
  private readonly admin = inject(AdminService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly fb = inject(FormBuilder).nonNullable;

  protected readonly titleMax = ANNOUNCEMENT_TITLE_MAX;
  protected readonly messageMax = ANNOUNCEMENT_MESSAGE_MAX;

  protected readonly form = this.fb.group({
    title: this.fb.control('', [Validators.required, notBlank, Validators.maxLength(ANNOUNCEMENT_TITLE_MAX)]),
    message: this.fb.control('', [Validators.required, notBlank, Validators.maxLength(ANNOUNCEMENT_MESSAGE_MAX)]),
  });
  private readonly value = toSignal(this.form.valueChanges, { initialValue: this.form.getRawValue() });
  protected readonly titleLength = computed(() => this.value().title?.length ?? 0);
  protected readonly messageLength = computed(() => this.value().message?.length ?? 0);

  protected readonly publishing = signal(false);
  protected readonly formError = signal<string | null>(null);

  // Geçmiş: backend her zaman en yeni önce sıralar; sort gönderilmez
  protected readonly query = createListQuery({
    fields: {},
    sortable: ['createdAt'],
    defaultSort: { field: 'createdAt', direction: 'desc' },
    defaultSize: 10,
  });
  private readonly history = rxResource({
    params: () => this.query.toHttpParams().delete('sort'),
    stream: ({ params }) => this.admin.announcements(params),
  });
  protected readonly page = linkedSignal<PageResponse<Announcement> | undefined, PageResponse<Announcement> | null>({
    source: () => (this.history.hasValue() ? this.history.value() : undefined),
    computation: (value, previous) => value ?? previous?.value ?? null,
  });
  protected readonly loading = this.history.isLoading;
  protected readonly loadFailed = computed(() => this.history.status() === 'error' && !this.page());

  protected retry(): void {
    this.history.reload();
  }

  protected async publish(): Promise<void> {
    if (this.publishing()) {
      return;
    }
    this.formError.set(null);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const title = this.form.controls.title.value.trim();
    const message = this.form.controls.message.value.trim();
    const ok = await this.confirm.ask({
      title: 'Duyuru yayınlansın mı?',
      message: `"${title}" tüm aktif kullanıcılara bildirim olarak gönderilecek. Yayınlanan duyuru geri alınamaz.`,
      confirmText: 'Yayınla',
    });
    if (!ok) {
      return;
    }
    this.publishing.set(true);
    this.admin.createAnnouncement({ title, message }).subscribe({
      next: () => {
        this.publishing.set(false);
        this.form.reset();
        this.toast.success('Duyuru yayınlandı', 'Bildirimler birkaç saniye içinde kullanıcılara ulaşır.');
        // Yeni duyuru en üstte: ilk sayfaya dön (zaten oradaysak URL değişmez, elle yenile)
        if (this.query.state().page === 0) {
          this.history.reload();
        } else {
          this.query.setPage(0);
        }
      },
      error: (error: unknown) => {
        this.publishing.set(false);
        this.formError.set(applyServerErrors(this.form, error));
      },
    });
  }
}
