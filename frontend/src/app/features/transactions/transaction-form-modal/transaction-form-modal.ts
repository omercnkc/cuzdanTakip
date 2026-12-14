import { Component, computed, effect, ElementRef, inject, input, OnInit, output, signal, viewChild } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { ToastService } from '../../../core/services/toast.service';
import { TODAY, toIsoDate } from '../../../shared/date/date-range';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import {
  Category,
  PAYMENT_METHOD_LABELS,
  PAYMENT_METHODS,
  PaymentMethod,
  Transaction,
  TransactionRequest,
  TransactionType,
  TYPE_TEXTS,
} from '../transaction.models';
import { TransactionsService } from '../transactions.service';
import { FocusTrap } from '../../../shared/a11y/focus-trap';

/** Backend TransactionRequest ile aynı: en fazla 13 tam + 2 ondalık hane; virgül de kabul edilir (Türkçe klavye). */
const AMOUNT_PATTERN = /^\d{1,13}([.,]\d{1,2})?$/;
export const DESCRIPTION_MAX = 255;

export function amountValidator(control: AbstractControl<string>): ValidationErrors | null {
  const raw = (control.value ?? '').trim();
  if (!raw) {
    return null; // required ayrı
  }
  if (!AMOUNT_PATTERN.test(raw)) {
    return { message: 'Tutar en fazla 2 ondalık haneli bir sayı olmalı (ör. 1250,50)' };
  }
  return Number(normalizeAmount(raw)) > 0 ? null : { message: "Tutar 0'dan büyük olmalı" };
}

/** "1250,5" → "1250.5": backend'e string gider, float'a çevrilmez (BigDecimal hassasiyeti korunur). */
export function normalizeAmount(raw: string): string {
  return raw.trim().replace(',', '.');
}

/** Kategori hataları kategori alanının altında gösterilir (form üstünde değil). */
const CATEGORY_ERRORS = {
  CATEGORY_NOT_FOUND: 'categoryId',
  CATEGORY_INACTIVE: 'categoryId',
  CATEGORY_TYPE_MISMATCH: 'categoryId',
};

/**
 * Gelir/gider ekle-düzenle penceresi. transaction verilirse düzenleme, yoksa ekleme.
 * Kaydedilince saved, vazgeçilince closed bildirir; pencereyi açıp kapatmak üst bileşenin işidir.
 */
@Component({
  selector: 'app-transaction-form-modal',
  imports: [FocusTrap, ReactiveFormsModule, FieldError],
  host: { '(document:keydown.escape)': 'cancel()' },
  templateUrl: './transaction-form-modal.html',
})
export class TransactionFormModal implements OnInit {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly transactions = inject(TransactionsService);
  private readonly toast = inject(ToastService);
  private readonly today = inject(TODAY);

  readonly type = input.required<TransactionType>();
  readonly transaction = input<Transaction | null>(null);
  /** Pasifler dahil tüm kategoriler; seçilebilenler burada süzülür. */
  readonly categories = input.required<Category[]>();

  readonly saved = output<Transaction>();
  readonly closed = output<void>();

  protected readonly paymentMethods = PAYMENT_METHODS;
  protected readonly paymentLabels = PAYMENT_METHOD_LABELS;
  protected readonly descriptionMax = DESCRIPTION_MAX;
  protected readonly saving = signal(false);
  protected readonly formError = signal<string | null>(null);
  private readonly amountInput = viewChild<ElementRef<HTMLInputElement>>('amountInput');

  protected readonly form = this.fb.group({
    categoryId: this.fb.control<number | null>(null, Validators.required),
    amount: this.fb.control('', [Validators.required, amountValidator]),
    transactionDate: this.fb.control('', Validators.required),
    description: this.fb.control('', Validators.maxLength(DESCRIPTION_MAX)),
    paymentMethod: this.fb.control<PaymentMethod | null>(null),
  });

  protected readonly isEdit = computed(() => this.transaction() !== null);
  protected readonly title = computed(
    () => `${TYPE_TEXTS[this.type()].singular} ${this.isEdit() ? 'düzenle' : 'ekle'}`,
  );

  /**
   * Seçilebilen kategoriler: bu tipteki aktifler. Düzenlenen kaydın kategorisi pasifse o da listede kalır
   * (backend kategori değişmediyse pasif kategoriye izin verir, bkz. TransactionService.resolveCategory).
   */
  protected readonly selectableCategories = computed(() => {
    const currentId = this.transaction()?.category.id;
    return this.categories().filter((c) => c.type === this.type() && (c.active || c.id === currentId));
  });

  constructor() {
    // Pencere açılınca imleç tutar alanına gelsin
    effect(() => this.amountInput()?.nativeElement.focus());
  }

  ngOnInit(): void {
    const tx = this.transaction();
    this.form.setValue(
      tx
        ? {
            categoryId: tx.category.id,
            amount: tx.amount.toFixed(2),
            transactionDate: tx.transactionDate,
            description: tx.description ?? '',
            paymentMethod: tx.paymentMethod,
          }
        : {
            categoryId: null,
            amount: '',
            transactionDate: toIsoDate(this.today()),
            description: '',
            paymentMethod: null,
          },
    );
  }

  protected isInactive(category: Category): boolean {
    return !category.active;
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
    const request: TransactionRequest = {
      type: this.type(),
      categoryId: value.categoryId!,
      amount: normalizeAmount(value.amount),
      transactionDate: value.transactionDate,
      description: value.description.trim() || null,
      paymentMethod: value.paymentMethod,
    };
    const tx = this.transaction();
    const call = tx ? this.transactions.update(tx.id, request) : this.transactions.create(request);

    this.saving.set(true);
    call.subscribe({
      next: (result) => {
        this.saving.set(false);
        this.toast.success(`${TYPE_TEXTS[this.type()].singular} ${tx ? 'güncellendi' : 'eklendi'}`);
        this.saved.emit(result);
      },
      error: (error: unknown) => {
        this.saving.set(false);
        this.formError.set(applyServerErrors(this.form, error, CATEGORY_ERRORS));
      },
    });
  }

  protected cancel(): void {
    if (!this.saving()) {
      this.closed.emit();
    }
  }
}
