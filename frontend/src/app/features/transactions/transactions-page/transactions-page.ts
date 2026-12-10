import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, linkedSignal, signal } from '@angular/core';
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
import {
  createListQuery,
  dateField,
  enumField,
  numberField,
  numberListField,
  stringField,
} from '../../../shared/list-query/list-query';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { CategoriesService } from '../../categories/categories.service';
import { TransactionFormModal } from '../transaction-form-modal/transaction-form-modal';
import {
  PAYMENT_METHOD_LABELS,
  PAYMENT_METHODS,
  PaymentMethod,
  SOURCE_ICONS,
  SOURCE_LABELS,
  Transaction,
  TRANSACTION_SOURCES,
  TransactionListResponse,
  TransactionSource,
  TransactionType,
  TYPE_TEXTS,
} from '../transaction.models';
import { TransactionsService } from '../transactions.service';

/**
 * Gelirler ve Giderler ekranı (plan §14.2 #3–4). Tip route data'dan gelir (withComponentInputBinding):
 *   { path: 'expenses', data: { type: 'EXPENSE' } }
 * Filtre/sayfa/sıralama URL'dedir (ListQuery); liste rxResource ile URL değiştikçe yeniden yüklenir.
 */
@Component({
  selector: 'app-transactions-page',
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
    TransactionFormModal,
  ],
  templateUrl: './transactions-page.html',
  styles: `
    .total-icon { width: 48px; height: 48px; border-radius: 50%; display: grid; place-items: center; font-size: 1.4rem; }
  `,
})
export class TransactionsPage {
  private readonly transactions = inject(TransactionsService);
  private readonly categoriesService = inject(CategoriesService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly fb = inject(FormBuilder);

  /** Route data'dan: 'INCOME' | 'EXPENSE'. */
  readonly type = input.required<TransactionType>();

  protected readonly query = createListQuery({
    fields: {
      categoryIds: numberListField(),
      startDate: dateField(),
      endDate: dateField(),
      minAmount: numberField({ min: 0 }),
      maxAmount: numberField({ min: 0 }),
      paymentMethod: enumField(PAYMENT_METHODS),
      source: enumField(TRANSACTION_SOURCES),
      q: stringField(),
    },
    // Backend TransactionSorts.ALLOWED ile aynı beyaz liste
    sortable: ['transactionDate', 'amount', 'createdAt'],
    defaultSort: { field: 'transactionDate', direction: 'desc' },
  });

  protected readonly texts = computed(() => TYPE_TEXTS[this.type()]);
  protected readonly isExpense = computed(() => this.type() === 'EXPENSE');
  protected readonly paymentMethods = PAYMENT_METHODS;
  protected readonly paymentLabels = PAYMENT_METHOD_LABELS;
  protected readonly sources = TRANSACTION_SOURCES;
  protected readonly sourceLabels = SOURCE_LABELS;
  protected readonly sourceIcons = SOURCE_ICONS;

  // ---------- veri ----------

  /** URL (query.state) ya da tip değişince yeniden çalışır; önceki istek iptal edilir (switchMap gibi). */
  private readonly listResource = rxResource({
    params: () => ({ type: this.type(), params: this.query.toHttpParams() }),
    stream: ({ params }) => this.transactions.list(params.type, params.params),
  });

  /**
   * rxResource params değişince 'loading' durumuna geçer ve value() undefined olur. Tablo her filtrede
   * iskelete dönmesin diye son başarılı yanıt tutulur; PagedTable yenilenirken onu soluk gösterir.
   */
  protected readonly data = linkedSignal<TransactionListResponse | undefined, TransactionListResponse | null>({
    source: () => (this.listResource.hasValue() ? this.listResource.value() : undefined),
    computation: (value, previous) => value ?? previous?.value ?? null,
  });

  protected readonly loading = this.listResource.isLoading;
  protected readonly loadFailed = computed(() => this.listResource.status() === 'error' && !this.data());

  /** Filtrelenmiş toplam: ekranın tipine göre gelir ya da gider toplamı (tüm sayfalar). */
  protected readonly total = computed(() => {
    const totals = this.data()?.totals;
    return totals ? (this.isExpense() ? totals.expense : totals.income) : null;
  });

  /** Pasifler dahil: eski kayıtları filtrelemek ve düzenlemek için gerekir. */
  private readonly categoriesResource = rxResource({
    params: () => this.type(),
    stream: ({ params }) => this.categoriesService.list(params, true),
    defaultValue: [],
  });
  protected readonly categories = this.categoriesResource.value;

  // ---------- filtre formu ----------

  protected readonly filterForm = this.fb.group({
    categoryId: this.fb.control<number | null>(null),
    dateRange: this.fb.nonNullable.control<DateRange>({ start: null, end: null }),
    // Tutar alanları her tuşta değil, alandan çıkınca (ya da Enter) uygulanır
    minAmount: this.fb.control<number | null>(null, { updateOn: 'blur' }),
    maxAmount: this.fb.control<number | null>(null, { updateOn: 'blur' }),
    paymentMethod: this.fb.control<PaymentMethod | null>(null),
    source: this.fb.control<TransactionSource | null>(null),
    q: this.fb.control<string | null>(null),
  });

  protected readonly amountRangeError = signal(false);

  // ---------- modal ----------

  /** undefined: kapalı · null: yeni kayıt · Transaction: düzenleme */
  protected readonly editing = signal<Transaction | null | undefined>(undefined);

  constructor() {
    // URL → form: sayfa açılışı, geri/ileri, "Temizle". emitEvent:false olmasa form → URL → form döngüsü olurdu.
    effect(() => {
      const f = this.query.state().filters;
      this.filterForm.setValue(
        {
          categoryId: f.categoryIds?.[0] ?? null,
          dateRange: { start: f.startDate, end: f.endDate },
          minAmount: f.minAmount,
          maxAmount: f.maxAmount,
          paymentMethod: f.paymentMethod,
          source: f.source,
          q: f.q,
        },
        { emitEvent: false },
      );
      this.amountRangeError.set(false);
    });

    // Elle yazılmış ?page=50 ya da başka sekmede silinen kayıtlar: son sayfanın ötesi boş tablo yerine son sayfaya gider
    effect(() => {
      const page = this.data()?.page;
      if (page && page.content.length === 0 && page.totalElements > 0 && page.page >= page.totalPages) {
        this.query.setPage(page.totalPages - 1);
      }
    });

    // Form → URL: query.patch sayfayı 0'a döndürür
    this.filterForm.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => {
      const v = this.filterForm.getRawValue();
      const min = v.minAmount;
      const max = v.maxAmount;
      // Backend FILTER_INVALID_AMOUNT_RANGE ile aynı kural; 400 alacak istek gönderilmez
      if (min !== null && max !== null && min > max) {
        this.amountRangeError.set(true);
        return;
      }
      this.amountRangeError.set(false);
      this.query.patch({
        categoryIds: v.categoryId === null ? null : [v.categoryId],
        startDate: v.dateRange.start,
        endDate: v.dateRange.end,
        minAmount: min,
        maxAmount: max,
        paymentMethod: v.paymentMethod,
        source: v.source,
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

  protected openEdit(tx: Transaction): void {
    this.editing.set(tx);
  }

  protected onSaved(): void {
    this.editing.set(undefined);
    this.listResource.reload();
  }

  protected async remove(tx: Transaction): Promise<void> {
    const ok = await this.confirm.ask({
      title: `${this.texts().singular} silinsin mi?`,
      message: `"${tx.description ?? tx.category.name}" kaydı silinecek. Bu işlem geri alınamaz.`,
      confirmText: 'Sil',
      danger: true,
    });
    if (!ok) {
      return;
    }
    this.transactions.delete(tx.id).subscribe(() => {
      this.toast.success(`${this.texts().singular} silindi`);
      const page = this.data()?.page;
      // Sayfadaki son kayıt silindiyse boş sayfa yerine bir önceki sayfa açılır
      if (page && page.content.length === 1 && page.page > 0) {
        this.query.setPage(page.page - 1);
      } else {
        this.listResource.reload();
      }
    });
  }
}
