import { Component, computed, effect, ElementRef, inject, input, OnInit, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { map } from 'rxjs';
import { ToastService } from '../../../core/services/toast.service';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { MemberBalance, Settlement } from '../group.models';
import { GroupsService } from '../groups.service';
import { maxPayable } from '../settle';
import { centsToDecimal, centsToNumber, parseCents } from '../split';
import { FocusTrap } from '../../../shared/a11y/focus-trap';

/** Alıcı ve tutarla ilgili sunucu hataları ilgili alanın altında gösterilir. */
const FIELD_ERRORS = {
  SETTLEMENT_EXCEEDS_DEBT: 'amount',
  SETTLEMENT_SELF: 'toUserId',
  SETTLEMENT_RECIPIENT_NOT_MEMBER: 'toUserId',
  SETTLEMENT_RECIPIENT_NOT_CREDITOR: 'toUserId',
};

/**
 * "Ödeme yap" penceresi (5.17): borçlu, alacaklı bir üyeye ödediğini bildirir. Alacaklı onaylayana kadar
 * bakiye değişmez. Girilebilecek en yüksek tutar (onay bekleyenler düşülerek) canlı gösterilir; aşılırsa
 * Kaydet pasif olur. Son söz sunucuda (422 SETTLEMENT_EXCEEDS_DEBT).
 */
@Component({
  selector: 'app-settlement-form-modal',
  imports: [FocusTrap, ReactiveFormsModule, FieldError, MoneyPipe],
  host: { '(document:keydown.escape)': 'cancel()' },
  templateUrl: './settlement-form-modal.html',
})
export class SettlementFormModal implements OnInit {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly groups = inject(GroupsService);
  private readonly toast = inject(ToastService);

  readonly groupId = input.required<number>();
  readonly myUserId = input.required<number>();
  readonly balances = input.required<MemberBalance[]>();
  /** Gruptaki onay bekleyen ödemeler: en yüksek tutar hesabında düşülür. */
  readonly pending = input<Settlement[]>([]);
  readonly currency = input('TRY');
  /** "Kim kime" satırından açılınca: alıcı ve önerilen tutar. */
  readonly toUserId = input<number | null>(null);
  readonly suggestedAmount = input<number | null>(null);

  readonly saved = output<Settlement>();
  readonly closed = output<void>();

  protected readonly saving = signal(false);
  protected readonly formError = signal<string | null>(null);
  private readonly amountInput = viewChild<ElementRef<HTMLInputElement>>('amountInput');

  protected readonly form = this.fb.group({
    toUserId: this.fb.control<number | null>(null, Validators.required),
    amount: this.fb.control('', Validators.required),
    note: this.fb.control('', Validators.maxLength(255)),
  });

  /** Alacaklı, aktif ve ben olmayan üyeler; en büyük alacaklı önce (API sırası). */
  protected readonly recipients = computed(() =>
    this.balances().filter((b) => b.active && b.balance > 0 && b.userId !== this.myUserId()),
  );
  protected readonly myDebtCents = computed(() => {
    const mine = this.balances().find((b) => b.userId === this.myUserId());
    return mine && mine.balance < 0 ? Math.round(-mine.balance * 100) : 0;
  });

  private readonly value = toSignal(this.form.valueChanges.pipe(map(() => this.form.getRawValue())), {
    initialValue: this.form.getRawValue(),
  });

  /** Seçili alıcıya ödenebilecek en fazla tutar (kuruş); alıcı seçilmemişse null. */
  protected readonly maxCents = computed(() => {
    const to = this.value().toUserId;
    return to === null ? null : maxPayable(this.myUserId(), to, this.balances(), this.pending());
  });
  protected readonly amountCents = computed(() => parseCents(this.value().amount));
  protected readonly amountError = computed(() => {
    const cents = this.amountCents();
    const max = this.maxCents();
    if (cents === null) {
      return 'Geçerli bir tutar girin (en fazla 2 ondalık)';
    }
    if (max !== null && cents > max) {
      return `En fazla ${this.format(max)} ödeyebilirsin`;
    }
    return null;
  });
  protected readonly canSave = computed(() => {
    const cents = this.amountCents();
    const max = this.maxCents();
    return !this.saving() && cents !== null && cents > 0 && max !== null && cents <= max;
  });

  constructor() {
    effect(() => this.amountInput()?.nativeElement.focus());
    // Alıcı değişince tutar o kişiye ödenebilecek en fazlaya ayarlanır (kullanıcı sonra düşürebilir)
    this.form.controls.toUserId.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => this.fillMax());
  }

  ngOnInit(): void {
    const to = this.toUserId() ?? this.recipients()[0]?.userId ?? null;
    this.form.controls.toUserId.setValue(to, { emitEvent: false });
    if (to !== null) {
      const max = maxPayable(this.myUserId(), to, this.balances(), this.pending());
      const suggested = this.suggestedAmount();
      const cents = suggested === null ? max : Math.min(Math.round(suggested * 100), max);
      this.form.controls.amount.setValue(cents > 0 ? centsToDecimal(cents).replace('.', ',') : '');
    }
  }

  /** Tutarı seçili alıcıya ödenebilecek en fazlaya ayarlar ("Tamamını öde" ve alıcı değişimi). */
  protected fillMax(): void {
    const to = this.form.controls.toUserId.value;
    const max = to === null ? null : maxPayable(this.myUserId(), to, this.balances(), this.pending());
    if (max !== null && max > 0) {
      this.form.controls.amount.setValue(centsToDecimal(max).replace('.', ','));
    }
  }

  protected money(cents: number): number {
    return centsToNumber(cents);
  }

  private format(cents: number): string {
    return `${centsToDecimal(cents).replace('.', ',')} ₺`;
  }

  protected submit(): void {
    if (this.saving()) {
      return;
    }
    this.formError.set(null);
    if (this.form.invalid || !this.canSave()) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const recipient = this.recipients().find((r) => r.userId === v.toUserId);
    this.saving.set(true);
    this.groups
      .createSettlement(this.groupId(), {
        toUserId: v.toUserId!,
        amount: centsToDecimal(this.amountCents()!),
        note: v.note.trim() || null,
      })
      .subscribe({
        next: (settlement) => {
          this.saving.set(false);
          this.toast.success('Ödeme bildirildi', `${recipient?.displayName ?? 'Alacaklı'} onaylayınca bakiyene işlenecek.`);
          this.saved.emit(settlement);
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
