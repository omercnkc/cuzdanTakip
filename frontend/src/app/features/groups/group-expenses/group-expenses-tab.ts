import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, linkedSignal, signal } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { CategoryBadge } from '../../../shared/components/category-badge/category-badge';
import { DateRangePicker } from '../../../shared/components/date-range-picker/date-range-picker';
import { FilterPanel } from '../../../shared/components/filter-panel/filter-panel';
import { PagedTable } from '../../../shared/components/paged-table/paged-table';
import { SearchInput } from '../../../shared/components/search-input/search-input';
import { SortHeader } from '../../../shared/components/sort-header/sort-header';
import { DateRange } from '../../../shared/date/date-range';
import { createListQuery, dateField, enumField, numberField, stringField } from '../../../shared/list-query/list-query';
import { PageResponse } from '../../../shared/models/page-response.model';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { onChange } from '../../../shared/signals/on-change';
import { GroupDetailStore } from '../group-detail/group-detail.store';
import { GroupExpenseFormModal } from '../group-expense-form-modal/group-expense-form-modal';
import {
  CATEGORY_INFO,
  EXPENSE_CATEGORIES,
  ExpenseCategory,
  GroupExpense,
  GroupExpenseSummary,
  SPLIT_LABELS,
} from '../group.models';
import { GroupsService } from '../groups.service';

/**
 * Grup detayı › Harcamalar sekmesi (5.16, plan §14.2 #11). Filtre/sayfa/sıralama URL'dedir (ListQuery):
 * /groups/5/expenses?paidBy=3&category=FOOD. Grup ve üyeler kabuğun {@link GroupDetailStore}'undan gelir.
 */
@Component({
  selector: 'app-group-expenses-tab',
  imports: [
    ReactiveFormsModule,
    DatePipe,
    MoneyPipe,
    PagedTable,
    SortHeader,
    FilterPanel,
    DateRangePicker,
    SearchInput,
    CategoryBadge,
    GroupExpenseFormModal,
  ],
  templateUrl: './group-expenses-tab.html',
})
export class GroupExpensesTab {
  protected readonly store = inject(GroupDetailStore);
  private readonly groups = inject(GroupsService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly fb = inject(FormBuilder);

  protected readonly query = createListQuery({
    fields: {
      paidBy: numberField({ min: 1 }),
      participantId: numberField({ min: 1 }),
      category: enumField(EXPENSE_CATEGORIES),
      startDate: dateField(),
      endDate: dateField(),
      minAmount: numberField({ min: 0 }),
      maxAmount: numberField({ min: 0 }),
      q: stringField(),
    },
    // Backend GroupExpenseSorts ile aynı beyaz liste
    sortable: ['expenseDate', 'amount', 'createdAt'],
    defaultSort: { field: 'expenseDate', direction: 'desc' },
  });

  protected readonly categories = EXPENSE_CATEGORIES;
  protected readonly categoryInfo = CATEGORY_INFO;
  protected readonly splitLabels = SPLIT_LABELS;
  protected readonly currency = computed(() => this.store.group()?.currency ?? 'TRY');

  // ---------- veri ----------

  private readonly listResource = rxResource({
    params: () => {
      const groupId = this.store.groupId();
      return groupId === null ? undefined : { groupId, params: this.query.toHttpParams() };
    },
    stream: ({ params }) => this.groups.expenses(params.groupId, params.params),
  });

  /** Filtre değişince tablo iskelete dönmesin: son başarılı yanıt tutulur (TransactionsPage ile aynı). */
  protected readonly data = linkedSignal<PageResponse<GroupExpenseSummary> | undefined, PageResponse<GroupExpenseSummary> | null>({
    source: () => (this.listResource.hasValue() ? this.listResource.value() : undefined),
    computation: (value, previous) => value ?? previous?.value ?? null,
  });

  protected readonly loading = this.listResource.isLoading;
  protected readonly loadFailed = computed(() => this.listResource.status() === 'error' && !this.data());

  // ---------- filtre formu ----------

  protected readonly filterForm = this.fb.group({
    paidBy: this.fb.control<number | null>(null),
    /** "Yalnız katıldıklarım": participantId = ben. */
    mine: this.fb.nonNullable.control(false),
    category: this.fb.control<ExpenseCategory | null>(null),
    dateRange: this.fb.nonNullable.control<DateRange>({ start: null, end: null }),
    minAmount: this.fb.control<number | null>(null, { updateOn: 'blur' }),
    maxAmount: this.fb.control<number | null>(null, { updateOn: 'blur' }),
    q: this.fb.control<string | null>(null),
  });

  protected readonly amountRangeError = signal(false);

  // ---------- modal ----------

  /** undefined: kapalı · null: yeni harcama · GroupExpense: düzenleme (paylarıyla) */
  protected readonly editing = signal<GroupExpense | null | undefined>(undefined);
  /** Düzenle tıklanınca detay yüklenirken o satırın düğmesi döner. */
  protected readonly openingId = signal<number | null>(null);

  constructor() {
    // Store yenilenince (kendi kaydım/silmem ya da başka üyenin harcaması) liste de tazelenir. Aynı turda sayfa
    // da değiştiyse (silince bir önceki sayfaya dönme) kaynak zaten yeni params'la yükleniyordur, reload() boşa düşer.
    onChange(this.store.version, () => this.listResource.reload());

    // URL → form (emitEvent:false: form → URL → form döngüsü olmasın)
    effect(() => {
      const f = this.query.state().filters;
      const me = this.store.myUserId();
      this.filterForm.setValue(
        {
          paidBy: f.paidBy,
          mine: f.participantId !== null && f.participantId === me,
          category: f.category,
          dateRange: { start: f.startDate, end: f.endDate },
          minAmount: f.minAmount,
          maxAmount: f.maxAmount,
          q: f.q,
        },
        { emitEvent: false },
      );
      this.amountRangeError.set(false);
    });

    // Son sayfanın ötesi (elle ?page=50 ya da silinen kayıtlar): son sayfaya git
    effect(() => {
      const page = this.data();
      if (page && page.content.length === 0 && page.totalElements > 0 && page.page >= page.totalPages) {
        this.query.setPage(page.totalPages - 1);
      }
    });

    // Form → URL
    this.filterForm.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => {
      const v = this.filterForm.getRawValue();
      if (v.minAmount !== null && v.maxAmount !== null && v.minAmount > v.maxAmount) {
        this.amountRangeError.set(true);
        return;
      }
      this.amountRangeError.set(false);
      this.query.patch({
        paidBy: v.paidBy,
        participantId: v.mine ? this.store.myUserId() : null,
        category: v.category,
        startDate: v.dateRange.start,
        endDate: v.dateRange.end,
        minAmount: v.minAmount,
        maxAmount: v.maxAmount,
        q: v.q,
      });
    });
  }

  protected retry(): void {
    this.listResource.reload();
  }

  protected openCreate(): void {
    this.editing.set(null);
  }

  /** Liste satırında paylar yok: düzenleme penceresi detayı (GET /expenses/{id}) alınca açılır. */
  protected openEdit(row: GroupExpenseSummary): void {
    const groupId = this.store.groupId();
    if (groupId === null || this.openingId() !== null) {
      return;
    }
    this.openingId.set(row.id);
    this.groups.expense(groupId, row.id).subscribe({
      next: (expense) => {
        this.openingId.set(null);
        this.editing.set(expense);
      },
      error: () => this.openingId.set(null),
    });
  }

  protected onSaved(): void {
    this.editing.set(undefined);
    this.refresh();
  }

  protected async remove(row: GroupExpenseSummary): Promise<void> {
    const groupId = this.store.groupId();
    if (groupId === null) {
      return;
    }
    const ok = await this.confirm.ask({
      title: 'Harcama silinsin mi?',
      message: `"${row.description}" harcaması silinecek; herkesin bakiyesi yeniden hesaplanır. Bu işlem geri alınamaz.`,
      confirmText: 'Sil',
      danger: true,
    });
    if (!ok) {
      return;
    }
    this.groups.deleteExpense(groupId, row.id).subscribe(() => {
      this.toast.success('Harcama silindi');
      const page = this.data();
      if (page && page.content.length === 1 && page.page > 0) {
        this.query.setPage(page.page - 1);
        this.store.reload();
      } else {
        this.refresh();
      }
    });
  }

  /** Store turu: başlıktaki bakiyem/üye bakiyeleri + (onChange ile) liste. */
  private refresh(): void {
    this.store.reload();
  }
}
