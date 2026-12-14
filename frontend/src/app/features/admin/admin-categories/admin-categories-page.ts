import { Component, computed, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { CategoryBadge } from '../../../shared/components/category-badge/category-badge';
import { EmptyState } from '../../../shared/components/empty-state/empty-state';
import { CategoryFormModal } from '../../categories/category-form-modal/category-form-modal';
import { TransactionType } from '../../transactions/transaction.models';
import { AdminCategory } from '../admin.models';
import { AdminService } from '../admin.service';

const TABS: readonly { type: TransactionType; label: string; icon: string }[] = [
  { type: 'EXPENSE', label: 'Gider', icon: 'bi-arrow-up-circle' },
  { type: 'INCOME', label: 'Gelir', icon: 'bi-arrow-down-circle' },
];

/**
 * Sistem kategorileri (plan §14.3 A3, görev 7.6): herkesin gördüğü kategorilerin CRUD'u. Liste küçük olduğu için
 * tek istekle gelir, sekme bellekte süzülür (?type= URL'de). Ekle/düzenle formu kullanıcı kategorileriyle aynı
 * bileşendir (scope="system"). Silmede backend karar verir: kod tarafından kullanılan kategori silinemez
 * (deletable=false → düğme yok), işlemlerde kullanılan kategori pasifleşir, kullanılmayan silinir.
 */
@Component({
  selector: 'app-admin-categories-page',
  imports: [CategoryBadge, EmptyState, CategoryFormModal],
  templateUrl: './admin-categories-page.html',
})
export class AdminCategoriesPage {
  private readonly admin = inject(AdminService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly router = inject(Router);

  /** ?type=INCOME; yoksa gider sekmesi. */
  readonly type = input<string>();

  protected readonly tabs = TABS;
  protected readonly activeType = computed<TransactionType>(() => (this.type() === 'INCOME' ? 'INCOME' : 'EXPENSE'));

  private readonly resource = rxResource({ stream: () => this.admin.categories(), defaultValue: [] });
  protected readonly loading = this.resource.isLoading;
  protected readonly loadFailed = computed(() => this.resource.status() === 'error');
  private readonly all = computed(() => (this.resource.hasValue() ? this.resource.value() : []));

  /** Aktifler önce, sonra ada göre (Türkçe sıralama). */
  protected readonly visible = computed(() =>
    this.all()
      .filter((c) => c.type === this.activeType())
      .sort((a, b) => Number(b.active) - Number(a.active) || a.name.localeCompare(b.name, 'tr')),
  );
  protected readonly counts = computed(() => ({
    EXPENSE: this.all().filter((c) => c.type === 'EXPENSE' && c.active).length,
    INCOME: this.all().filter((c) => c.type === 'INCOME' && c.active).length,
  }));

  /** undefined: kapalı · null: yeni · AdminCategory: düzenleme */
  protected readonly editing = signal<AdminCategory | null | undefined>(undefined);
  protected readonly busyId = signal<number | null>(null);

  protected selectTab(type: TransactionType): void {
    void this.router.navigate([], { queryParams: { type: type === 'EXPENSE' ? null : type }, replaceUrl: true });
  }

  protected retry(): void {
    this.resource.reload();
  }

  protected onSaved(): void {
    this.editing.set(undefined);
    this.resource.reload();
  }

  protected async remove(category: AdminCategory): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Sistem kategorisi silinsin mi?',
      message:
        `"${category.name}" tüm kullanıcıların listesinden kalkacak. Herhangi bir kayıtta kullanılıyorsa silinmez, ` +
        'pasifleştirilir: eski kayıtlar korunur ama yeni kayıtta seçilemez.',
      confirmText: 'Sil',
      danger: true,
    });
    if (!ok) {
      return;
    }
    this.busyId.set(category.id);
    this.admin.deleteCategory(category.id).subscribe({
      next: (result) => {
        this.busyId.set(null);
        if (result.result === 'DEACTIVATED') {
          this.toast.info('Kategori pasifleştirildi', 'Kullanıcıların kayıtlarında geçtiği için silinmedi.');
        } else {
          this.toast.success('Kategori silindi');
        }
        this.resource.reload();
      },
      error: () => this.busyId.set(null),
    });
  }

  /** Backend create: aynı adlı pasif sistem kategorisi yeniden aktifleşir (aynı id). */
  protected reactivate(category: AdminCategory): void {
    this.busyId.set(category.id);
    this.admin
      .createCategory({ name: category.name, type: category.type, icon: category.icon, color: category.color })
      .subscribe({
        next: () => {
          this.busyId.set(null);
          this.toast.success(`"${category.name}" yeniden etkinleştirildi`);
          this.resource.reload();
        },
        error: () => {
          this.busyId.set(null);
          this.toast.error('Kategori etkinleştirilemedi');
        },
      });
  }
}
