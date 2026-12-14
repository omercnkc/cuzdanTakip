import { Component, computed, effect, ElementRef, inject, input, OnInit, output, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormArray, FormBuilder, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { map } from 'rxjs';
import { ToastService } from '../../../core/services/toast.service';
import { TODAY, toIsoDate } from '../../../shared/date/date-range';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { amountValidator } from '../../transactions/transaction-form-modal/transaction-form-modal';
import {
  CATEGORY_INFO,
  EXPENSE_CATEGORIES,
  ExpenseCategory,
  GroupExpense,
  GroupExpenseRequest,
  Member,
  SPLIT_LABELS,
  SPLIT_TYPES,
  SplitType,
} from '../group.models';
import { GroupsService } from '../groups.service';
import {
  centsToDecimal,
  centsToNumber,
  equalSplit,
  exactStatus,
  parseCents,
  parsePercent,
  PERCENT_SCALE,
  percentageSplit,
  percentStatus,
} from '../split';
import { FocusTrap } from '../../../shared/a11y/focus-trap';

/** Pay editörünün form satırı: EQUAL'de included, EXACT'te amount, PERCENTAGE'de percent kullanılır. */
type ShareGroup = FormGroup<{ included: FormControl<boolean>; amount: FormControl<string>; percent: FormControl<string> }>;

/** Pay editörünün bir satırı: grubun bir üyesi (ya da düzenlenen harcamada payı olan eski üye). */
interface Row {
  userId: number;
  name: string;
  /** Gruptan ayrılmış: sunucu bu kişiye pay kabul etmez (GROUP_EXPENSE_USER_NOT_MEMBER), çıkarılmalı. */
  former: boolean;
}

/** Satırın hesaplanmış görünümü (şablon bunu çizer). */
interface RowView extends Row {
  index: number;
  /** EXACT/PERCENTAGE alanı geçersiz (biçim ya da 0–100 dışı). */
  invalid: boolean;
  /** Kayıtta bu kişiye düşecek tutar (kuruş); hesaplanamıyorsa null. */
  shareCents: number | null;
}

/** "33.33" → "33,33": kullanıcıya virgüllü gösterilir; parseCents ikisini de kabul eder. */
const toInput = (value: number | null | undefined) => (value === null || value === undefined ? '' : value.toFixed(2).replace('.', ','));

/**
 * Grup harcaması ekle/düzenle penceresi (5.16). Bölüştürme tipine göre pay editörü değişir:
 * <ul>
 *   <li>EQUAL: paylaşacak kişiler işaretlenir; kişi başı tutar canlı gösterilir</li>
 *   <li>EXACT: her kişinin tutarı; toplam harcama tutarına eşit olmalı</li>
 *   <li>PERCENTAGE: her kişinin yüzdesi; toplam %100 olmalı</li>
 * </ul>
 * Kalan tutar/yüzde canlı gösterilir ve toplam tutmazsa Kaydet pasif olur. Hesap split.ts'te, backend
 * SplitCalculator ile aynı kurallarla (kuruş tam sayı, artan kuruş ödeyene); son söz yine sunucudadır.
 */
@Component({
  selector: 'app-group-expense-form-modal',
  imports: [FocusTrap, ReactiveFormsModule, FieldError, MoneyPipe],
  host: { '(document:keydown.escape)': 'cancel()' },
  templateUrl: './group-expense-form-modal.html',
  styles: `
    .share-input { width: 8rem; }
    .share-row { min-height: 2.5rem; }
  `,
})
export class GroupExpenseFormModal implements OnInit {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly groups = inject(GroupsService);
  private readonly toast = inject(ToastService);
  private readonly today = inject(TODAY);

  readonly groupId = input.required<number>();
  readonly members = input.required<Member[]>();
  readonly myUserId = input<number | null>(null);
  readonly currency = input('TRY');
  /** Düzenlenecek harcama (paylarıyla); null: yeni harcama. */
  readonly expense = input<GroupExpense | null>(null);

  readonly saved = output<GroupExpense>();
  readonly closed = output<void>();

  protected readonly categories = EXPENSE_CATEGORIES;
  protected readonly categoryInfo = CATEGORY_INFO;
  protected readonly splitTypes = SPLIT_TYPES;
  protected readonly splitLabels = SPLIT_LABELS;

  protected readonly saving = signal(false);
  protected readonly formError = signal<string | null>(null);
  protected readonly isEdit = computed(() => this.expense() !== null);
  private readonly descriptionInput = viewChild<ElementRef<HTMLInputElement>>('descriptionInput');

  protected readonly form = this.fb.group({
    description: this.fb.control('', [Validators.required, Validators.maxLength(255)]),
    amount: this.fb.control('', [Validators.required, amountValidator]),
    category: this.fb.control<ExpenseCategory>('OTHER'),
    expenseDate: this.fb.control(toIsoDate(this.today()), Validators.required),
    paidByUserId: this.fb.control<number | null>(null, Validators.required),
    splitType: this.fb.control<SplitType>('EQUAL'),
    shares: this.fb.array<ShareGroup>([]),
  });

  /** Satırlar (üyeler + gerekiyorsa eski üyeler); form dizisiyle aynı sırada. */
  protected readonly rows = signal<Row[]>([]);
  /** Ödeyen seçeneği: aktif üyeler; düzenlemede ödeyen gruptan ayrıldıysa o da. */
  protected readonly payerOptions = signal<{ userId: number; name: string }[]>([]);

  /** Formun canlı değeri: valueChanges sinyale çevrilir, tüm hesaplar buradan türetilir. */
  private readonly value = toSignal(this.form.valueChanges.pipe(map(() => this.form.getRawValue())), {
    initialValue: this.form.getRawValue(),
  });

  protected readonly splitType = computed(() => this.value().splitType);
  /** Geçersiz tutar 0 sayılır: alanın kendi hatası zaten gösterilir. */
  protected readonly totalCents = computed(() => parseCents(this.value().amount) ?? 0);

  /** Pay editörünün tüm hesabı: satır görünümleri + alt satır durumu. */
  protected readonly split = computed(() => {
    const { splitType, shares, paidByUserId } = this.value();
    const total = this.totalCents();
    const rows = this.rows();

    if (splitType === 'EQUAL') {
      const ids = rows.filter((_, i) => shares[i]?.included).map((r) => r.userId);
      const preview = equalSplit(total, ids, paidByUserId);
      return {
        rows: rows.map((r, i) => ({ ...r, index: i, invalid: false, shareCents: preview.get(r.userId) ?? null })),
        status: { unit: 'people' as const, allocated: ids.length, remaining: 0, balanced: ids.length > 0 },
        perPerson: ids.length > 0 ? Math.floor(total / ids.length) : null,
        hasInvalid: false,
      };
    }

    const parse = splitType === 'EXACT' ? parseCents : parsePercent;
    const values = rows.map((_, i) => parse(splitType === 'EXACT' ? shares[i]?.amount : shares[i]?.percent));
    const hasInvalid = values.some((v) => v === null);
    const valid = values.map((v) => v ?? 0);

    if (splitType === 'EXACT') {
      const status = exactStatus(total, valid.filter((v) => v > 0));
      return {
        rows: rows.map((r, i) => ({ ...r, index: i, invalid: values[i] === null, shareCents: values[i] })),
        status: { ...status, balanced: status.balanced && !hasInvalid },
        perPerson: null,
        hasInvalid,
      };
    }

    const portions = rows.map((r, i) => ({ userId: r.userId, basisPoints: valid[i] })).filter((p) => p.basisPoints > 0);
    const status = percentStatus(portions.map((p) => p.basisPoints));
    const preview = percentageSplit(total, portions, paidByUserId);
    return {
      rows: rows.map((r, i) => ({ ...r, index: i, invalid: values[i] === null, shareCents: preview.get(r.userId) ?? null })),
      status: { ...status, balanced: status.balanced && !hasInvalid },
      perPerson: null,
      hasInvalid,
    };
  });

  protected readonly rowViews = computed<RowView[]>(() => this.split().rows);
  protected readonly status = computed(() => this.split().status);
  /** Eski üyeye pay kalmışsa sunucu reddeder; kullanıcı önce o satırı boşaltmalı. */
  protected readonly formerWithShare = computed(() => this.rowViews().some((r) => r.former && (r.shareCents ?? 0) > 0));
  protected readonly canSave = computed(
    () => !this.saving() && this.status().balanced && this.totalCents() > 0 && !this.formerWithShare(),
  );

  constructor() {
    effect(() => this.descriptionInput()?.nativeElement.focus());
  }

  ngOnInit(): void {
    const expense = this.expense();
    const members = this.members();
    const memberIds = new Set(members.map((m) => m.userId));
    const formerShares = (expense?.shares ?? []).filter((s) => !memberIds.has(s.userId));
    const rows: Row[] = [
      ...members.map((m) => ({ userId: m.userId, name: m.displayName, former: false })),
      ...formerShares.map((s) => ({ userId: s.userId, name: s.displayName, former: true })),
    ];

    const payers = members.map((m) => ({ userId: m.userId, name: m.displayName }));
    if (expense && !memberIds.has(expense.paidByUserId)) {
      payers.push({ userId: expense.paidByUserId, name: `${expense.paidByName} (ayrıldı)` });
    }
    this.payerOptions.set(payers);

    const shareOf = new Map((expense?.shares ?? []).map((s) => [s.userId, s]));
    for (const row of rows) {
      const share = shareOf.get(row.userId);
      this.form.controls.shares.push(this.shareGroup(
        // Yeni harcamada herkes paylaşır (en sık durum); düzenlemede payı olanlar
        expense ? !!share : true,
        expense?.splitType === 'EXACT' ? toInput(share?.amount) : '',
        expense?.splitType === 'PERCENTAGE' ? toInput(share?.percent) : '',
      ));
    }
    this.rows.set(rows);

    if (expense) {
      this.form.patchValue({
        description: expense.description,
        amount: toInput(expense.amount),
        category: expense.category,
        expenseDate: expense.expenseDate,
        paidByUserId: expense.paidByUserId,
        splitType: expense.splitType,
      });
    } else {
      const me = this.myUserId();
      this.form.controls.paidByUserId.setValue(me !== null && memberIds.has(me) ? me : (members[0]?.userId ?? null));
    }
  }

  private shareGroup(included: boolean, amount: string, percent: string): ShareGroup {
    return this.fb.group({ included, amount, percent });
  }

  protected get shareControls(): FormArray<ShareGroup> {
    return this.form.controls.shares;
  }

  // ---------- kısayollar ----------

  protected selectAll(included: boolean): void {
    this.form.controls.shares.controls.forEach((group, i) => {
      group.controls.included.setValue(included && !this.rows()[i].former, { emitEvent: false });
    });
    this.form.updateValueAndValidity();
  }

  /**
   * EXACT/PERCENTAGE'de alanları eşit doldurur (eski üyeler hariç): tutarı ya da %100'ü equalSplit ile böler,
   * artan kuruş / baz puan ödeyene. Kullanıcı sonra istediği satırı düzeltir.
   */
  protected fillEqually(): void {
    const type = this.splitType();
    const ids = this.rows().filter((r) => !r.former).map((r) => r.userId);
    const whole = type === 'EXACT' ? this.totalCents() : 100 * PERCENT_SCALE;
    const parts = equalSplit(whole, ids, this.value().paidByUserId);
    this.form.controls.shares.controls.forEach((group, i) => {
      const part = parts.get(this.rows()[i].userId);
      const text = part === undefined ? '' : centsToDecimal(part).replace('.', ',');
      group.controls[type === 'EXACT' ? 'amount' : 'percent'].setValue(text, { emitEvent: false });
    });
    this.form.updateValueAndValidity();
  }

  protected money(cents: number): number {
    return centsToNumber(cents);
  }

  protected percent(basisPoints: number): string {
    return centsToDecimal(basisPoints).replace('.', ',').replace(/,00$/, '');
  }

  // ---------- kaydet ----------

  protected submit(): void {
    if (this.saving()) {
      return;
    }
    this.formError.set(null);
    if (!this.form.controls.description.value.trim()) {
      this.form.controls.description.setErrors({ required: true });
    }
    if (this.form.invalid || !this.canSave()) {
      this.form.markAllAsTouched();
      return;
    }

    const request = this.buildRequest();
    const current = this.expense();
    const call = current
      ? this.groups.updateExpense(this.groupId(), current.id, request)
      : this.groups.createExpense(this.groupId(), request);

    this.saving.set(true);
    call.subscribe({
      next: (result) => {
        this.saving.set(false);
        this.toast.success(current ? 'Harcama güncellendi' : 'Harcama eklendi');
        this.saved.emit(result);
      },
      error: (error: unknown) => {
        this.saving.set(false);
        this.formError.set(applyServerErrors(this.form, error));
      },
    });
  }

  private buildRequest(): GroupExpenseRequest {
    const v = this.form.getRawValue();
    const base = {
      description: v.description.trim(),
      amount: centsToDecimal(this.totalCents()),
      paidByUserId: v.paidByUserId!,
      category: v.category,
      expenseDate: v.expenseDate,
      splitType: v.splitType,
    };
    const rows = this.rows();
    if (v.splitType === 'EQUAL') {
      return { ...base, participantIds: rows.filter((_, i) => v.shares[i].included).map((r) => r.userId), shares: null };
    }
    const exact = v.splitType === 'EXACT';
    const shares = rows
      .map((r, i) => ({ userId: r.userId, value: (exact ? parseCents(v.shares[i].amount) : parsePercent(v.shares[i].percent)) ?? 0 }))
      .filter((s) => s.value > 0)
      .map((s) => ({
        userId: s.userId,
        amount: exact ? centsToDecimal(s.value) : null,
        percent: exact ? null : centsToDecimal(s.value),
      }));
    return { ...base, participantIds: null, shares };
  }

  protected cancel(): void {
    if (!this.saving()) {
      this.closed.emit();
    }
  }
}
