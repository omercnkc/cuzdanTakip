import { Component, effect, ElementRef, inject, input, OnInit, output, signal, viewChild } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { TODAY, toIsoDate } from '../../../shared/date/date-range';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { amountValidator, normalizeAmount } from '../../transactions/transaction-form-modal/transaction-form-modal';
import { PAYMENT_METHOD_LABELS, PAYMENT_METHODS, PaymentMethod } from '../../transactions/transaction.models';
import { Bill, BillPayResponse } from '../bill.models';
import { BillsService } from '../bills.service';
import { FocusTrap } from '../../../shared/a11y/focus-trap';

const FIELD_ERRORS = { BILL_PAID_DATE_IN_FUTURE: 'paidDate' };

const FUTURE_DATE = 'Ödeme tarihi bugünden sonra olamaz';

/**
 * Fatura öde penceresi. Tutar faturanın tutarıyla, tarih bugünle dolu gelir; değiştirilebilir (indirim, gecikme
 * faizi, dün ödenmiş). Ödeme gider kaydı oluşturur; her ay tekrarlanan faturada gelecek ayın faturası açılır.
 */
@Component({
  selector: 'app-bill-pay-modal',
  imports: [FocusTrap, ReactiveFormsModule, FieldError, MoneyPipe],
  host: { '(document:keydown.escape)': 'cancel()' },
  templateUrl: './bill-pay-modal.html',
})
export class BillPayModal implements OnInit {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly bills = inject(BillsService);
  private readonly today = inject(TODAY);

  readonly bill = input.required<Bill>();

  readonly paid = output<BillPayResponse>();
  readonly closed = output<void>();

  protected readonly methods = PAYMENT_METHODS;
  protected readonly methodLabels = PAYMENT_METHOD_LABELS;
  protected readonly maxDate = toIsoDate(this.today());
  protected readonly saving = signal(false);
  protected readonly formError = signal<string | null>(null);
  private readonly amountInput = viewChild<ElementRef<HTMLInputElement>>('amountInput');

  protected readonly form = this.fb.group({
    paidAmount: this.fb.control('', [Validators.required, amountValidator]),
    paidDate: this.fb.control('', [Validators.required, this.notInFuture.bind(this)]),
    paymentMethod: this.fb.control<PaymentMethod | null>(null),
  });

  constructor() {
    effect(() => this.amountInput()?.nativeElement.focus());
  }

  ngOnInit(): void {
    this.form.setValue({
      paidAmount: this.bill().amount.toFixed(2),
      paidDate: this.maxDate,
      paymentMethod: null,
    });
  }

  /** Backend BILL_PAID_DATE_IN_FUTURE kuralının ön kontrolü (ISO tarihler metin olarak da sıralanır). */
  private notInFuture(control: AbstractControl): ValidationErrors | null {
    return control.value && control.value > this.maxDate ? { message: FUTURE_DATE } : null;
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
    this.saving.set(true);
    this.bills
      .pay(this.bill().id, {
        paidAmount: normalizeAmount(value.paidAmount),
        paidDate: value.paidDate,
        paymentMethod: value.paymentMethod,
      })
      .subscribe({
        next: (result) => {
          this.saving.set(false);
          this.paid.emit(result);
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
