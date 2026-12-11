import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { CategoryBadge } from '../../../shared/components/category-badge/category-badge';
import { EmptyState } from '../../../shared/components/empty-state/empty-state';
import { MonthPicker } from '../../../shared/components/month-picker/month-picker';
import { TODAY } from '../../../shared/date/date-range';
import { formatPeriod, isValidPeriod, shiftPeriod, toPeriod } from '../../../shared/date/month';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { CategoriesService } from '../../categories/categories.service';
import { BudgetBar } from '../budget-bar/budget-bar';
import { BudgetFormModal, BudgetScope } from '../budget-form-modal/budget-form-modal';
import { BudgetCopyResponse, BudgetStatus, LEVEL_TONES } from '../budget.models';
import { BudgetsService } from '../budgets.service';

/** Ekleme/düzenleme penceresinin durumu: undefined kapalı. */
type Editing = { budget: BudgetStatus | null; scope: BudgetScope | null } | undefined;

/**
 * Bütçeler ekranı (plan §14.2 #7). Ay ?period=2026-12 ile URL'de (yoksa bu ay). Üstte toplam bütçe, altında
 * kategori bütçeleri; her biri limit / harcanan / kalan ve seviyeye göre renkli ilerleme çubuğu.
 */
@Component({
  selector: 'app-budgets-page',
  imports: [DecimalPipe, MoneyPipe, BudgetBar, CategoryBadge, EmptyState, MonthPicker, BudgetFormModal],
  templateUrl: './budgets-page.html',
})
export class BudgetsPage {
  private readonly budgetsService = inject(BudgetsService);
  private readonly categoriesService = inject(CategoriesService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly router = inject(Router);
  private readonly today = inject(TODAY);

  /** ?period=2026-12; yoksa ya da geçersizse bu ay. */
  readonly period = input<string>();

  protected readonly thisMonth = toPeriod(this.today());
  protected readonly activePeriod = computed(() => {
    const value = this.period();
    return isValidPeriod(value) ? value : this.thisMonth;
  });
  protected readonly previousPeriod = computed(() => shiftPeriod(this.activePeriod(), -1));
  protected readonly previousLabel = computed(() => formatPeriod(this.previousPeriod()));
  protected readonly tones = LEVEL_TONES;

  // ---------- veri ----------

  private readonly statusResource = rxResource({
    params: () => this.activePeriod(),
    stream: ({ params }) => this.budgetsService.status(params),
  });
  protected readonly loading = this.statusResource.isLoading;
  protected readonly loadFailed = computed(() => this.statusResource.status() === 'error');
  private readonly items = computed(() => (this.statusResource.hasValue() ? this.statusResource.value() : []));
  protected readonly loaded = computed(() => this.statusResource.hasValue());
  protected readonly total = computed(() => this.items().find((b) => b.category === null) ?? null);
  protected readonly categoryBudgets = computed(() => this.items().filter((b) => b.category !== null));
  protected readonly empty = computed(() => this.loaded() && this.items().length === 0);
  /** Bu ay bütçesi olanlar (forma: aynı kategori iki kez listelenmesin). */
  protected readonly taken = computed(() => this.items().map((b) => b.category?.id ?? null));
  protected readonly exceededCount = computed(() => this.categoryBudgets().filter((b) => b.level === 'EXCEEDED').length);

  /** Form modalı için gider kategorileri; yalnızca modal açılınca yüklenir. */
  private readonly categoriesResource = rxResource({
    params: () => (this.editing() !== undefined ? true : undefined),
    stream: () => this.categoriesService.list('EXPENSE'),
    defaultValue: [],
  });
  protected readonly categories = computed(() =>
    this.categoriesResource.hasValue() ? this.categoriesResource.value() : [],
  );

  // ---------- durum ----------

  protected readonly editing = signal<Editing>(undefined);
  protected readonly copying = signal(false);
  protected readonly busyId = signal<number | null>(null);

  protected selectPeriod(period: string): void {
    void this.router.navigate([], {
      queryParams: { period: period === this.thisMonth ? null : period },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  protected retry(): void {
    this.statusResource.reload();
  }

  protected openCreate(scope: BudgetScope | null = null): void {
    this.editing.set({ budget: null, scope });
  }

  protected openEdit(budget: BudgetStatus): void {
    this.editing.set({ budget, scope: null });
  }

  protected onSaved(): void {
    this.editing.set(undefined);
    this.statusResource.reload();
  }

  /** Kalan ya da aşım metni: "Kalan 350,00 ₺" / "120,00 ₺ aşıldı". */
  protected isOver(budget: BudgetStatus): boolean {
    return budget.remaining < 0;
  }

  protected copyPrevious(): void {
    if (this.copying()) {
      return;
    }
    const from = this.previousPeriod();
    this.copying.set(true);
    this.budgetsService.copy(from, this.activePeriod()).subscribe({
      next: (result) => {
        this.copying.set(false);
        this.reportCopy(result, formatPeriod(from));
        if (result.copied > 0) {
          this.statusResource.reload();
        }
      },
      error: () => this.copying.set(false),
    });
  }

  private reportCopy({ copied, skipped }: BudgetCopyResponse, fromLabel: string): void {
    const skippedNote = skipped > 0 ? `${skipped} bütçe bu ayda zaten olduğu ya da kategorisi pasif olduğu için atlandı.` : undefined;
    if (copied > 0) {
      this.toast.success(`${fromLabel} ayından ${copied} bütçe kopyalandı`, skippedNote);
    } else if (skipped > 0) {
      this.toast.info('Kopyalanacak yeni bütçe yok', skippedNote);
    } else {
      this.toast.info(`${fromLabel} için bütçe yok`, 'Önce o aya bütçe ekle ya da bu ay için yeni bütçe oluştur.');
    }
  }

  protected async remove(budget: BudgetStatus): Promise<void> {
    const name = budget.category ? `${budget.category.name} bütçesi` : 'Toplam bütçe';
    const ok = await this.confirm.ask({
      title: 'Bütçe silinsin mi?',
      message: `${name} (${formatPeriod(budget.period)}) silinecek. Harcamalar silinmez.`,
      confirmText: 'Sil',
      danger: true,
    });
    if (!ok) {
      return;
    }
    this.busyId.set(budget.id);
    this.budgetsService.delete(budget.id).subscribe({
      next: () => {
        this.busyId.set(null);
        this.toast.success('Bütçe silindi');
        this.statusResource.reload();
      },
      error: () => this.busyId.set(null),
    });
  }
}
