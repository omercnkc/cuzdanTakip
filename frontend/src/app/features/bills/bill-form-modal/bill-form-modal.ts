import { Component, computed, effect, ElementRef, inject, input, OnInit, output, signal, viewChild } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ToastService } from '../../../core/services/toast.service';
import { TODAY, toIsoDate } from '../../../shared/date/date-range';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { amountValidator, normalizeAmount } from '../../transactions/transaction-form-modal/transaction-form-modal';
import { Category } from '../../transactions/transaction.models';
import { Bill, BILL_NAME_MAX, BillRecurrence, BillRequest } from '../bill.models';
import { BillsService } from '../bills.service';
import { FocusTrap } from '../../../shared/a11y/focus-trap';

/** Kategori hataları kategori alanının altında gösterilir (form üstünde değil). */
const FIELD_ERRORS = {
  CATEGORY_NOT_FOUND: 'categoryId',
  CATEGORY_INACTIVE: 'categoryId',
  BILL_CATEGORY_NOT_EXPENSE: 'categoryId',
};

/**
 * Fatura ekle/düzenle penceresi. bill verilirse düzenleme. Ödenmiş fatura buraya gelmez (ekranda düzenle
 * butonu yok; backend de 409 BILL_ALREADY_PAID verir). Durum seçilmez: geçmiş son ödeme tarihi gecikmiş sayılır.
 */
@Component({
  selector: 'app-bill-form-modal',
  imports: [FocusTrap, ReactiveFormsModule, FieldError],
  host: { '(document:keydown.escape)': 'cancel()' },
  templateUrl: './bill-form-modal.html',
})
export class BillFormModal implements OnInit {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly bills = inject(BillsService);
  private readonly toast = inject(ToastService);
  private readonly today = inject(TODAY);

  readonly bill = input<Bill | null>(null);
  /** Gider kategorileri, pasifler dahil; seçilebilenler burada süzülür. */
  readonly categories = input.required<Category[]>();

  readonly saved = output<Bill>();
  readonly closed = output<void>();

  protected readonly nameMax = BILL_NAME_MAX;
  protected readonly saving = signal(false);
  protected readonly formError = signal<string | null>(null);
  private readonly nameInput = viewChild<ElementRef<HTMLInputElement>>('nameInput');

  protected readonly form = this.fb.group({
    name: this.fb.control('', [Validators.required, Validators.maxLength(BILL_NAME_MAX)]),
    categoryId: this.fb.control<number | null>(null, Validators.required),
    amount: this.fb.control('', [Validators.required, amountValidator]),
    dueDate: this.fb.control('', Validators.required),
    recurrence: this.fb.control<BillRecurrence>('NONE'),
  });

  protected readonly isEdit = computed(() => this.bill() !== null);

  /** Aktif gider kategorileri; düzenlenen faturanın kategorisi pasifse o da listede kalır. */
  protected readonly selectableCategories = computed(() => {
    const currentId = this.bill()?.category.id;
    return this.categories().filter((c) => c.type === 'EXPENSE' && (c.active || c.id === currentId));
  });

  constructor() {
    effect(() => this.nameInput()?.nativeElement.focus());
  }

  ngOnInit(): void {
    const b = this.bill();
    this.form.setValue(
      b
        ? {
            name: b.name,
            categoryId: b.category.id,
            amount: b.amount.toFixed(2),
            dueDate: b.dueDate,
            recurrence: b.recurrence,
          }
        : { name: '', categoryId: null, amount: '', dueDate: toIsoDate(this.today()), recurrence: 'NONE' },
    );
  }

  protected submit(): void {
    if (this.saving()) {
      return;
    }
    this.formError.set(null);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const request: BillRequest = {
      name: value.name.trim(),
      categoryId: value.categoryId!,
      amount: normalizeAmount(value.amount),
      dueDate: value.dueDate,
      recurrence: value.recurrence,
    };
    const current = this.bill();
    const call = current ? this.bills.update(current.id, request) : this.bills.create(request);

    this.saving.set(true);
    call.subscribe({
      next: (result) => {
        this.saving.set(false);
        this.toast.success(current ? 'Fatura güncellendi' : 'Fatura eklendi');
        this.saved.emit(result);
      },
      error: (error: unknown) => {
        this.saving.set(false);
        this.formError.set(applyServerErrors(this.form, error, FIELD_ERRORS));
      },
    });
  }

  protected cancel(): void {
    if (!this.saving()) {
      this.closed.emit();
    }
  }
}
