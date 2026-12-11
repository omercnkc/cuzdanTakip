import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input, linkedSignal, signal } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { CategoryBadge } from '../../../shared/components/category-badge/category-badge';
import { DateRangePicker } from '../../../shared/components/date-range-picker/date-range-picker';
import { PagedTable } from '../../../shared/components/paged-table/paged-table';
import { SortHeader } from '../../../shared/components/sort-header/sort-header';
import { DateRange, TODAY } from '../../../shared/date/date-range';
import { createListQuery, dateField } from '../../../shared/list-query/list-query';
import { PageResponse } from '../../../shared/models/page-response.model';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { CategoriesService } from '../../categories/categories.service';
import { BillFormModal } from '../bill-form-modal/bill-form-modal';
import { BillPayModal } from '../bill-pay-modal/bill-pay-modal';
import { Bill, BILL_STATUSES, BillPayResponse, BillStatus, dueBadge } from '../bill.models';
import { BillsService } from '../bills.service';

const TABS: readonly { status: BillStatus; label: string; empty: string }[] = [
  { status: 'PENDING', label: 'Bekleyen', empty: 'Bekleyen fatura yok' },
  { status: 'OVERDUE', label: 'Gecikmiş', empty: 'Gecikmiş fatura yok' },
  { status: 'PAID', label: 'Ödenmiş', empty: 'Ödenmiş fatura yok' },
];

/**
 * Faturalar ekranı (plan §14.2 #5). Faturalar her ay birikir: durum sekmesi backend'e status olarak gider ve
 * liste sayfalanır (plan §15). Sekme ?status= (varsayılan bekleyen), son ödeme tarihi aralığı, sayfa ve
 * sıralama URL'dedir. Ödenmiş sekmesi en son ödenen önce açılır.
 */
@Component({
  selector: 'app-bills-page',
  imports: [
    ReactiveFormsModule,
    DatePipe,
    MoneyPipe,
    PagedTable,
    SortHeader,
    DateRangePicker,
    CategoryBadge,
    BillFormModal,
    BillPayModal,
  ],
  templateUrl: './bills-page.html',
})
export class BillsPage {
  private readonly bills = inject(BillsService);
  private readonly categoriesService = inject(CategoriesService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly router = inject(Router);
  private readonly today = inject(TODAY);

  /** ?status=OVERDUE | PAID; yoksa ya da geçersizse bekleyen. */
  readonly status = input<string>();

  protected readonly tabs = TABS;
  protected readonly activeStatus = computed<BillStatus>(() => {
    const value = this.status() as BillStatus;
    return BILL_STATUSES.includes(value) ? value : 'PENDING';
  });
  protected readonly isPaidTab = computed(() => this.activeStatus() === 'PAID');
  protected readonly emptyTitle = computed(() => TABS.find((t) => t.status === this.activeStatus())!.empty);

  protected readonly query = createListQuery({
    fields: { startDate: dateField(), endDate: dateField() },
    // Backend BillService sıralama beyaz listesiyle aynı
    sortable: ['dueDate', 'amount', 'paidDate', 'createdAt'],
    defaultSort: { field: 'dueDate', direction: 'asc' },
  });

  // ---------- veri ----------

  private readonly listResource = rxResource({
    params: () => this.query.toHttpParams().set('status', this.activeStatus()),
    stream: ({ params }) => this.bills.list(params),
  });

  /** Filtre/sayfa değişirken tablo iskelete dönmesin: son başarılı yanıt tutulur (işlemler ekranındaki gibi). */
  protected readonly page = linkedSignal<PageResponse<Bill> | undefined, PageResponse<Bill> | null>({
    source: () => (this.listResource.hasValue() ? this.listResource.value() : undefined),
    computation: (value, previous) => value ?? previous?.value ?? null,
  });
  protected readonly loading = this.listResource.isLoading;
  protected readonly loadFailed = computed(() => this.listResource.status() === 'error' && !this.page());

  /** Gecikmiş sekmesindeki kırmızı sayı: hangi sekmede olunursa olunsun gecikmiş fatura görünsün. */
  private readonly overdueResource = rxResource({ stream: () => this.bills.count('OVERDUE'), defaultValue: 0 });
  protected readonly overdueCount = computed(() => (this.overdueResource.hasValue() ? this.overdueResource.value() : 0));

  /** Form modalı için gider kategorileri; yalnızca modal açılınca yüklenir. */
  private readonly categoriesResource = rxResource({
    params: () => (this.editing() !== undefined ? true : undefined),
    stream: () => this.categoriesService.list('EXPENSE', true),
    defaultValue: [],
  });
  protected readonly categories = computed(() =>
    this.categoriesResource.hasValue() ? this.categoriesResource.value() : [],
  );

  // ---------- filtre ----------

  protected readonly dateRange = new FormControl<DateRange>({ start: null, end: null }, { nonNullable: true });

  // ---------- modallar ----------

  /** undefined: kapalı · null: yeni · Bill: düzenleme */
  protected readonly editing = signal<Bill | null | undefined>(undefined);
  protected readonly paying = signal<Bill | null>(null);
  protected readonly busyId = signal<number | null>(null);

  constructor() {
    // URL → filtre kutusu (açılış, geri/ileri, temizle)
    effect(() => {
      const f = this.query.state().filters;
      this.dateRange.setValue({ start: f.startDate, end: f.endDate }, { emitEvent: false });
    });
    // Filtre → URL (sayfa 0'a döner)
    this.dateRange.valueChanges.pipe(takeUntilDestroyed()).subscribe((range) =>
      this.query.patch({ startDate: range.start, endDate: range.end }),
    );
    // Son sayfanın ötesi (ör. son kayıt ödendi/silindi) boş tablo yerine son sayfaya gider
    effect(() => {
      const p = this.page();
      if (p && p.content.length === 0 && p.totalElements > 0 && p.page >= p.totalPages) {
        this.query.setPage(p.totalPages - 1);
      }
    });
  }

  protected due(bill: Bill) {
    return dueBadge(bill.dueDate, this.today());
  }

  /** Sekme değişince sayfa ve sıralama sıfırlanır; ödenmişler en son ödenen önce. Tarih filtresi korunur. */
  protected selectTab(status: BillStatus): void {
    void this.router.navigate([], {
      queryParams: {
        status: status === 'PENDING' ? null : status,
        page: null,
        sort: status === 'PAID' ? 'paidDate,desc' : null,
      },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  protected retry(): void {
    this.listResource.reload();
  }

  protected openCreate(): void {
    this.editing.set(null);
  }

  protected openEdit(bill: Bill): void {
    this.editing.set(bill);
  }

  protected onSaved(): void {
    this.editing.set(undefined);
    this.refresh();
  }

  protected onPaid(result: BillPayResponse): void {
    this.paying.set(null);
    const next = result.nextBill;
    if (next) {
      const due = new Intl.DateTimeFormat('tr-TR', { day: 'numeric', month: 'long' }).format(new Date(`${next.dueDate}T00:00:00`));
      this.toast.success(`"${result.bill.name}" ödendi`, `Gelecek ayın faturası açıldı (son gün ${due}).`);
    } else {
      this.toast.success(`"${result.bill.name}" ödendi`, 'Ödeme gider olarak kaydedildi.');
    }
    this.refresh();
  }

  protected async remove(bill: Bill): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Fatura silinsin mi?',
      message:
        bill.status === 'PAID'
          ? `"${bill.name}" silinecek. Ödemeyle oluşan gider kaydı Giderler ekranında kalır.`
          : `"${bill.name}" silinecek. Bu işlem geri alınamaz.`,
      confirmText: 'Sil',
      danger: true,
    });
    if (!ok) {
      return;
    }
    this.busyId.set(bill.id);
    this.bills.delete(bill.id).subscribe({
      next: () => {
        this.busyId.set(null);
        this.toast.success('Fatura silindi');
        this.refresh();
      },
      error: () => this.busyId.set(null),
    });
  }

  private refresh(): void {
    this.listResource.reload();
    this.overdueResource.reload();
  }
}
