import { Component, computed, effect, ElementRef, inject, input, OnInit, output, signal, viewChild } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { ToastService } from '../../../core/services/toast.service';
import { TODAY, toIsoDate } from '../../../shared/date/date-range';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { amountValidator, normalizeAmount } from '../../transactions/transaction-form-modal/transaction-form-modal';
import { Category } from '../../transactions/transaction.models';
import {
  BILLING_CYCLES,
  BillingCycle,
  CYCLE_LABELS,
  DEFAULT_REMINDER_DAYS,
  REMINDER_DAYS_MAX,
  Subscription,
  SUBSCRIPTION_NAME_MAX,
  SubscriptionRequest,
} from '../subscription.models';
import { SubscriptionsService } from '../subscriptions.service';
import { FocusTrap } from '../../../shared/a11y/focus-trap';

/** Kategori ve tarih hataları ilgili alanın altında gösterilir (form üstünde değil). */
const FIELD_ERRORS = {
  CATEGORY_NOT_FOUND: 'categoryId',
  CATEGORY_INACTIVE: 'categoryId',
  SUBSCRIPTION_CATEGORY_NOT_EXPENSE: 'categoryId',
  SUBSCRIPTION_END_BEFORE_START: 'endDate',
};

/** Grup doğrulayıcı: bitiş tarihi başlangıçtan önce olamaz (backend SUBSCRIPTION_END_BEFORE_START ile aynı kural). */
export function endNotBeforeStart(group: AbstractControl): ValidationErrors | null {
  const end = group.get('endDate')!;
  const start = group.get('startDate')!.value as string;
  const invalid = !!end.value && !!start && end.value < start; // ISO tarihler metin olarak da sıralanır
  const { message: _old, ...others } = end.errors ?? {};
  const next: ValidationErrors = invalid ? { ...others, message: END_BEFORE_START } : others;
  end.setErrors(Object.keys(next).length ? next : null);
  return null;
}

const END_BEFORE_START = 'Bitiş tarihi başlangıç tarihinden önce olamaz';

/**
 * Abonelik ekle/düzenle penceresi. subscription verilirse düzenleme. İptal edilmiş abonelik buraya gelmez
 * (ekranda düzenle butonu yok; backend de 409 verir).
 */
@Component({
  selector: 'app-subscription-form-modal',
  imports: [FocusTrap, ReactiveFormsModule, FieldError],
  host: { '(document:keydown.escape)': 'cancel()' },
  templateUrl: './subscription-form-modal.html',
})
export class SubscriptionFormModal implements OnInit {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly subscriptions = inject(SubscriptionsService);
  private readonly toast = inject(ToastService);
  private readonly today = inject(TODAY);

  readonly subscription = input<Subscription | null>(null);
  /** Gider kategorileri, pasifler dahil; seçilebilenler burada süzülür. */
  readonly categories = input.required<Category[]>();

  readonly saved = output<Subscription>();
  readonly closed = output<void>();

  protected readonly cycles = BILLING_CYCLES;
  protected readonly cycleLabels = CYCLE_LABELS;
  protected readonly nameMax = SUBSCRIPTION_NAME_MAX;
  protected readonly reminderMax = REMINDER_DAYS_MAX;
  protected readonly saving = signal(false);
  protected readonly formError = signal<string | null>(null);
  private readonly nameInput = viewChild<ElementRef<HTMLInputElement>>('nameInput');

  protected readonly form = this.fb.group(
    {
      name: this.fb.control('', [Validators.required, Validators.maxLength(SUBSCRIPTION_NAME_MAX)]),
      categoryId: this.fb.control<number | null>(null, Validators.required),
      amount: this.fb.control('', [Validators.required, amountValidator]),
      billingCycle: this.fb.control<BillingCycle>('MONTHLY'),
      startDate: this.fb.control('', Validators.required),
      endDate: this.fb.control(''),
      reminderDaysBefore: this.fb.control(DEFAULT_REMINDER_DAYS, [
        Validators.required,
        Validators.min(0),
        Validators.max(REMINDER_DAYS_MAX),
      ]),
      autoCreateExpense: this.fb.control(true),
    },
    { validators: endNotBeforeStart },
  );

  protected readonly isEdit = computed(() => this.subscription() !== null);

  /** Bu tipteki aktif kategoriler; düzenlenen aboneliğin kategorisi pasifse o da listede kalır. */
  protected readonly selectableCategories = computed(() => {
    const currentId = this.subscription()?.category.id;
    return this.categories().filter((c) => c.type === 'EXPENSE' && (c.active || c.id === currentId));
  });

  constructor() {
    effect(() => this.nameInput()?.nativeElement.focus());
  }

  ngOnInit(): void {
    const s = this.subscription();
    this.form.setValue(
      s
        ? {
            name: s.name,
            categoryId: s.category.id,
            amount: s.amount.toFixed(2),
            billingCycle: s.billingCycle,
            startDate: s.startDate,
            endDate: s.endDate ?? '',
            reminderDaysBefore: s.reminderDaysBefore,
            autoCreateExpense: s.autoCreateExpense,
          }
        : {
            name: '',
            categoryId: null,
            amount: '',
            billingCycle: 'MONTHLY',
            startDate: toIsoDate(this.today()),
            endDate: '',
            reminderDaysBefore: DEFAULT_REMINDER_DAYS,
            autoCreateExpense: true,
          },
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
    const request: SubscriptionRequest = {
      name: value.name.trim(),
      categoryId: value.categoryId!,
      amount: normalizeAmount(value.amount),
      billingCycle: value.billingCycle,
      startDate: value.startDate,
      endDate: value.endDate || null,
      reminderDaysBefore: Number(value.reminderDaysBefore),
      autoCreateExpense: value.autoCreateExpense,
    };
    const current = this.subscription();
    const call = current ? this.subscriptions.update(current.id, request) : this.subscriptions.create(request);

    this.saving.set(true);
    call.subscribe({
      next: (result) => {
        this.saving.set(false);
        this.toast.success(current ? 'Abonelik güncellendi' : 'Abonelik eklendi');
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
