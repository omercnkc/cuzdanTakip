import { Component, computed, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { CategoryBadge } from '../../../shared/components/category-badge/category-badge';
import { EmptyState } from '../../../shared/components/empty-state/empty-state';
import { Category, TransactionType } from '../../transactions/transaction.models';
import { CategoriesService } from '../categories.service';
import { CategoryFormModal } from '../category-form-modal/category-form-modal';

const TABS: readonly { type: TransactionType; label: string; icon: string }[] = [
  { type: 'EXPENSE', label: 'Gider kategorileri', icon: 'bi-arrow-up-circle' },
  { type: 'INCOME', label: 'Gelir kategorileri', icon: 'bi-arrow-down-circle' },
];

/**
 * Kategoriler ekranı (plan §14.2 #9). Liste küçük olduğu için tek istekle (iki tip, pasifler dahil) gelir;
 * sekme ve arama bellekte süzülür (plan §15: "az kayıt → frontend"). Seçili sekme ?type= query param'ında
 * tutulur ve withComponentInputBinding ile input olarak gelir.
 */
@Component({
  selector: 'app-categories-page',
  imports: [CategoryBadge, EmptyState, CategoryFormModal],
  templateUrl: './categories-page.html',
})
export class CategoriesPage {
  private readonly categoriesService = inject(CategoriesService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly router = inject(Router);

  /** ?type=INCOME; yoksa ya da geçersizse gider sekmesi. */
  readonly type = input<string>();

  protected readonly tabs = TABS;
  protected readonly activeType = computed<TransactionType>(() => (this.type() === 'INCOME' ? 'INCOME' : 'EXPENSE'));
  protected readonly search = signal('');

  /** Params yok: yalnızca ilk açılışta ve reload() ile çalışır. */
  private readonly resource = rxResource({
    stream: () => this.categoriesService.list(undefined, true),
    defaultValue: [],
  });
  protected readonly loading = this.resource.isLoading;
  protected readonly loadFailed = computed(() => this.resource.status() === 'error');
  private readonly all = computed(() => (this.resource.hasValue() ? this.resource.value() : []));

  protected readonly visible = computed(() => {
    const term = this.search().trim().toLocaleLowerCase('tr');
    const ofType = this.all().filter(
      (c) => c.type === this.activeType() && (!term || c.name.toLocaleLowerCase('tr').includes(term)),
    );
    return {
      system: ofType.filter((c) => c.system),
      mine: ofType.filter((c) => !c.system && c.active),
      inactive: ofType.filter((c) => !c.system && !c.active),
    };
  });

  /** Sekme başlığındaki sayılar: aramadan bağımsız, yalnızca aktif kendi kategorilerin. */
  protected readonly counts = computed(() => {
    const mine = this.all().filter((c) => !c.system && c.active);
    return { EXPENSE: mine.filter((c) => c.type === 'EXPENSE').length, INCOME: mine.filter((c) => c.type === 'INCOME').length };
  });

  /** undefined: kapalı · null: yeni · Category: düzenleme */
  protected readonly editing = signal<Category | null | undefined>(undefined);
  protected readonly busyId = signal<number | null>(null);

  protected selectTab(type: TransactionType): void {
    void this.router.navigate([], { queryParams: { type: type === 'EXPENSE' ? null : type }, replaceUrl: true });
  }

  protected onSearch(event: Event): void {
    this.search.set((event.target as HTMLInputElement).value);
  }

  protected retry(): void {
    this.resource.reload();
  }

  protected openCreate(): void {
    this.editing.set(null);
  }

  protected openEdit(category: Category): void {
    this.editing.set(category);
  }

  protected onSaved(): void {
    this.editing.set(undefined);
    this.resource.reload();
  }

  protected async remove(category: Category): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Kategori silinsin mi?',
      message:
        `"${category.name}" silinecek. Geçmiş kayıtlarda kullanılıyorsa silinmez, pasifleştirilir: ` +
        'eski kayıtlar korunur ama yeni kayıtta seçilemez.',
      confirmText: 'Sil',
      danger: true,
    });
    if (!ok) {
      return;
    }
    this.busyId.set(category.id);
    this.categoriesService.delete(category.id).subscribe({
      next: (result) => {
        this.busyId.set(null);
        if (result.result === 'DEACTIVATED') {
          this.toast.info('Kategori pasifleştirildi', 'Geçmiş kayıtlarda kullanıldığı için silinmedi.');
        } else {
          this.toast.success('Kategori silindi');
        }
        this.resource.reload();
      },
      error: () => this.busyId.set(null),
    });
  }

  /** Backend create: aynı ada sahip kendi pasif kategorin yeniden aktifleşir (aynı id döner). */
  protected reactivate(category: Category): void {
    this.busyId.set(category.id);
    this.categoriesService
      .create({ name: category.name, type: category.type, icon: category.icon, color: category.color })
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
