import { Component, computed, effect, ElementRef, inject, input, OnInit, output, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Observable } from 'rxjs';
import { ToastService } from '../../../core/services/toast.service';
import { CategoryBadge } from '../../../shared/components/category-badge/category-badge';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { AdminService } from '../../admin/admin.service';
import { Category, TransactionType } from '../../transactions/transaction.models';
import { CategoriesService } from '../categories.service';
import {
  CATEGORY_COLORS,
  CATEGORY_ICONS,
  CATEGORY_NAME_MAX,
  COLOR_PATTERN,
  ICON_PATTERN,
} from '../category-options';
import { FocusTrap } from '../../../shared/a11y/focus-trap';

/** Ad çakışması (409) ad alanının altında gösterilir. */
const NAME_ERRORS = { CATEGORY_NAME_EXISTS: 'name' };

/** Formun düzenlediği alanlar: kullanıcı kategorisi (Category) ve sistem kategorisi (AdminCategory) ikisi de uyar. */
export type EditableCategory = Pick<Category, 'id' | 'name' | 'type' | 'icon' | 'color'>;

/**
 * Kategori ekle/düzenle. category verilirse düzenleme: tip kilitlidir ve PUT gövdesine girmez
 * (disabled kontrol form.value'da yer almaz).
 * scope="system" (7.6, yönetim paneli): aynı form sistem kategorisini /api/admin/categories'e kaydeder.
 */
@Component({
  selector: 'app-category-form-modal',
  imports: [FocusTrap, ReactiveFormsModule, FieldError, CategoryBadge],
  host: { '(document:keydown.escape)': 'cancel()' },
  templateUrl: './category-form-modal.html',
  styles: `
    .icon-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(2.5rem, 1fr)); gap: .35rem; }
    .icon-option { aspect-ratio: 1; display: grid; place-items: center; font-size: 1.15rem; padding: 0; }
    .swatch { width: 2rem; height: 2rem; border-radius: 50%; border: 2px solid transparent; padding: 0;
      box-shadow: inset 0 0 0 2px #fff; }
    .swatch.selected { border-color: var(--bs-body-color); }
    .swatch:focus-visible, .icon-option:focus-visible { outline: 2px solid var(--bs-primary); outline-offset: 2px; }
    .color-input { width: 2.5rem; height: 2rem; padding: .15rem; }
  `,
})
export class CategoryFormModal implements OnInit {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly categories = inject(CategoriesService);
  private readonly admin = inject(AdminService);
  private readonly toast = inject(ToastService);

  readonly category = input<EditableCategory | null>(null);
  /** user: kendi kategorin (/api/categories) · system: herkese görünen sistem kategorisi (yalnızca ADMIN). */
  readonly scope = input<'user' | 'system'>('user');
  /** Yeni kategoride başlangıç tipi (açık sekme). */
  readonly defaultType = input<TransactionType>('EXPENSE');

  readonly saved = output<void>();
  readonly closed = output<void>();

  protected readonly icons = CATEGORY_ICONS;
  protected readonly colors = CATEGORY_COLORS;
  protected readonly nameMax = CATEGORY_NAME_MAX;
  protected readonly saving = signal(false);
  protected readonly formError = signal<string | null>(null);
  private readonly nameInput = viewChild<ElementRef<HTMLInputElement>>('nameInput');

  protected readonly form = this.fb.group({
    name: this.fb.control('', [Validators.required, Validators.maxLength(CATEGORY_NAME_MAX)]),
    type: this.fb.control<TransactionType>('EXPENSE'),
    icon: this.fb.control('bi-tag', [Validators.required, Validators.pattern(ICON_PATTERN)]),
    color: this.fb.control(CATEGORY_COLORS[0], [Validators.required, Validators.pattern(COLOR_PATTERN)]),
  });

  /** Canlı önizleme: form her değiştiğinde rozet güncellenir. */
  private readonly value = toSignal(this.form.valueChanges, { initialValue: this.form.getRawValue() });
  protected readonly preview = computed(() => {
    const v = { ...this.form.getRawValue(), ...this.value() };
    return { name: v.name.trim() || 'Kategori adı', icon: v.icon, color: v.color };
  });

  protected readonly isEdit = computed(() => this.category() !== null);

  constructor() {
    effect(() => this.nameInput()?.nativeElement.focus());
  }

  ngOnInit(): void {
    const c = this.category();
    if (c) {
      this.form.setValue({ name: c.name, type: c.type, icon: c.icon, color: c.color.toUpperCase() });
      this.form.controls.type.disable();
    } else {
      this.form.controls.type.setValue(this.defaultType());
    }
  }

  protected selectIcon(icon: string): void {
    this.form.controls.icon.setValue(icon);
  }

  protected selectColor(color: string): void {
    this.form.controls.color.setValue(color.toUpperCase());
  }

  protected onCustomColor(event: Event): void {
    this.selectColor((event.target as HTMLInputElement).value);
  }

  /** Ok tuşlarıyla ikon ızgarasında gezinme (radiogroup klavye davranışı). */
  protected moveIcon(event: KeyboardEvent): void {
    const step = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[event.key];
    if (!step) {
      return;
    }
    event.preventDefault();
    const index = this.icons.findIndex((o) => o.icon === this.form.controls.icon.value);
    const next = this.icons[(index + step + this.icons.length) % this.icons.length];
    this.selectIcon(next.icon);
    (event.currentTarget as HTMLElement).querySelector<HTMLElement>(`[data-icon="${next.icon}"]`)?.focus();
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
    const { name, icon, color } = this.form.getRawValue();
    const body = { name: name.trim(), icon, color };
    const current = this.category();
    const type = this.form.controls.type.value;
    const call: Observable<unknown> =
      this.scope() === 'system'
        ? current
          ? this.admin.updateCategory(current.id, body)
          : this.admin.createCategory({ ...body, type })
        : current
          ? this.categories.update(current.id, body)
          : this.categories.create({ ...body, type });

    this.saving.set(true);
    call.subscribe({
      next: () => {
        this.saving.set(false);
        this.toast.success(current ? 'Kategori güncellendi' : 'Kategori eklendi');
        this.saved.emit();
      },
      error: (error: unknown) => {
        this.saving.set(false);
        this.formError.set(applyServerErrors(this.form, error, NAME_ERRORS));
      },
    });
  }

  protected cancel(): void {
    if (!this.saving()) {
      this.closed.emit();
    }
  }
}
