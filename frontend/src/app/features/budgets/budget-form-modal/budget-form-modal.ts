import { Component, computed, effect, ElementRef, inject, input, OnInit, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ToastService } from '../../../core/services/toast.service';
import { formatPeriod } from '../../../shared/date/month';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { amountValidator, normalizeAmount } from '../../transactions/transaction-form-modal/transaction-form-modal';
import { Category } from '../../transactions/transaction.models';
import { Budget, BudgetStatus, DEFAULT_ALERT_THRESHOLD } from '../budget.models';
import { BudgetsService } from '../budgets.service';
import { FocusTrap } from '../../../shared/a11y/focus-trap';

export type BudgetScope = 'TOTAL' | 'CATEGORY';

/** Kategori ve "zaten var" hataları kategori alanının altında gösterilir. */
const FIELD_ERRORS = {
  CATEGORY_NOT_FOUND: 'categoryId',
  CATEGORY_INACTIVE: 'categoryId',
  BUDGET_CATEGORY_NOT_EXPENSE: 'categoryId',
  BUDGET_ALREADY_EXISTS: 'categoryId',
};

/**
 * Bütçe ekle/düzenle penceresi. Ay sayfada seçilir. Eklerken toplam ya da kategori bütçesi seçilir; bu ay
 * bütçesi olan kategori (ve toplam bütçe varsa toplam) listelenmez. Düzenlemede yalnızca limit ve eşik değişir.
 */
@Component({
  selector: 'app-budget-form-modal',
  imports: [FocusTrap, ReactiveFormsModule, FieldError],
  host: { '(document:keydown.escape)': 'cancel()' },
  templateUrl: './budget-form-modal.html',
})
export class BudgetFormModal implements OnInit {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly budgets = inject(BudgetsService);
  private readonly toast = inject(ToastService);

  readonly budget = input<BudgetStatus | null>(null);
  readonly period = input.required<string>();
  /** Gider kategorileri (pasifler dahil gelebilir; yalnızca aktifler seçilebilir). */
  readonly categories = input.required<Category[]>();
  /** Bu ay bütçesi olanlar: kategori id'leri, toplam bütçe için null. */
  readonly taken = input<readonly (number | null)[]>([]);
  /** Eklerken başlangıç seçimi ("Toplam bütçe belirle" kısayolu TOTAL ile açar). */
  readonly scope = input<BudgetScope | null>(null);

  readonly saved = output<Budget>();
  readonly closed = output<void>();

  protected readonly saving = signal(false);
  protected readonly formError = signal<string | null>(null);
  private readonly limitInput = viewChild<ElementRef<HTMLInputElement>>('limitInput');

  protected readonly form = this.fb.group({
    scope: this.fb.control<BudgetScope>('CATEGORY'),
    categoryId: this.fb.control<number | null>(null, Validators.required),
    limitAmount: this.fb.control('', [Validators.required, amountValidator]),
    alertThreshold: this.fb.control(DEFAULT_ALERT_THRESHOLD, [Validators.required, Validators.min(1), Validators.max(100)]),
  });

  protected readonly isEdit = computed(() => this.budget() !== null);
  protected readonly periodLabel = computed(() => formatPeriod(this.period()));
  protected readonly totalTaken = computed(() => this.taken().includes(null));
  protected readonly selectableCategories = computed(() =>
    this.categories().filter((c) => c.type === 'EXPENSE' && c.active && !this.taken().includes(c.id)),
  );
  protected readonly title = computed(() => {
    const b = this.budget();
    if (!b) {
      return 'Bütçe ekle';
    }
    return b.category ? `${b.category.name} bütçesini düzenle` : 'Toplam bütçeyi düzenle';
  });

  constructor() {
    effect(() => this.limitInput()?.nativeElement.focus());
    // Toplam bütçede kategori yok: alan kapatılınca doğrulamadan da çıkar
    this.form.controls.scope.valueChanges.pipe(takeUntilDestroyed()).subscribe((scope) => {
      const category = this.form.controls.categoryId;
      if (scope === 'TOTAL') {
        category.disable();
      } else {
        category.enable();
      }
    });
  }

  ngOnInit(): void {
    const b = this.budget();
    if (b) {
      this.form.setValue({
        scope: b.category ? 'CATEGORY' : 'TOTAL',
        categoryId: b.category?.id ?? null,
        limitAmount: b.limitAmount.toFixed(2),
        alertThreshold: b.alertThreshold,
      });
      this.form.controls.scope.disable();
      this.form.controls.categoryId.disable();
      return;
    }
    const wanted = this.scope() ?? (this.totalTaken() ? 'CATEGORY' : 'TOTAL');
    this.form.controls.scope.setValue(wanted === 'TOTAL' && this.totalTaken() ? 'CATEGORY' : wanted);
    if (this.totalTaken()) {
      this.form.controls.scope.disable({ emitEvent: false });
    }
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
    const limitAmount = normalizeAmount(value.limitAmount);
    const alertThreshold = Number(value.alertThreshold);
    const current = this.budget();
    const call = current
      ? this.budgets.update(current.id, { limitAmount, alertThreshold })
      : this.budgets.create({
          categoryId: value.scope === 'TOTAL' ? null : value.categoryId,
          period: this.period(),
          limitAmount,
          alertThreshold,
        });

    this.saving.set(true);
    call.subscribe({
      next: (result) => {
        this.saving.set(false);
        this.toast.success(current ? 'Bütçe güncellendi' : 'Bütçe eklendi');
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
