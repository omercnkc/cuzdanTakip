import { Component, computed, effect, ElementRef, inject, input, OnInit, output, signal, viewChild } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { Group } from '../group.models';
import { GroupsService } from '../groups.service';
import { FocusTrap } from '../../../shared/a11y/focus-trap';

/**
 * Grup oluşturma (5.15) ve düzenleme (5.18, Üyeler sekmesinde OWNER) penceresi. Ad zorunlu (en fazla 100),
 * açıklama isteğe bağlı (en fazla 255); sınırlar backend'deki GroupRequest ile aynı.
 */
@Component({
  selector: 'app-group-form-modal',
  imports: [FocusTrap, ReactiveFormsModule, FieldError],
  host: { '(document:keydown.escape)': 'cancel()' },
  templateUrl: './group-form-modal.html',
})
export class GroupFormModal implements OnInit {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly groups = inject(GroupsService);

  /** Düzenlenecek grup; null: yeni grup. */
  readonly group = input<Group | null>(null);
  readonly saved = output<Group>();
  readonly closed = output<void>();

  protected readonly saving = signal(false);
  protected readonly formError = signal<string | null>(null);
  protected readonly isEdit = computed(() => this.group() !== null);
  private readonly nameInput = viewChild<ElementRef<HTMLInputElement>>('nameInput');

  protected readonly form = this.fb.group({
    name: this.fb.control('', [Validators.required, Validators.maxLength(100)]),
    description: this.fb.control('', Validators.maxLength(255)),
  });

  constructor() {
    effect(() => this.nameInput()?.nativeElement.focus());
  }

  ngOnInit(): void {
    const group = this.group();
    if (group) {
      this.form.setValue({ name: group.name, description: group.description ?? '' });
    }
  }

  protected submit(): void {
    if (this.saving()) {
      return;
    }
    this.formError.set(null);
    const { name, description } = this.form.getRawValue();
    // Yalnızca boşluktan oluşan ad "boş" sayılır (backend @NotBlank)
    if (!name.trim()) {
      this.form.controls.name.setErrors({ required: true });
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    this.saving.set(true);
    const request = { name: name.trim(), description: description.trim() || null };
    const current = this.group();
    const call = current ? this.groups.update(current.id, request) : this.groups.create(request);
    call.subscribe({
      next: (group) => {
        this.saving.set(false);
        this.saved.emit(group);
      },
      error: (error: unknown) => {
        this.saving.set(false);
        this.formError.set(applyServerErrors(this.form, error));
      },
    });
  }

  protected cancel(): void {
    if (!this.saving()) {
      this.closed.emit();
    }
  }
}
