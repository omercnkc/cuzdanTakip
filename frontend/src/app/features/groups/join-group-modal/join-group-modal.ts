import { Component, effect, ElementRef, inject, output, signal, viewChild } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { Group, INVITE_CODE_PATTERN, normalizeInviteCode } from '../group.models';
import { GroupsService } from '../groups.service';
import { FocusTrap } from '../../../shared/a11y/focus-trap';

/** Kodla ilgili tüm sunucu hataları kod alanının altında gösterilir. */
const FIELD_ERRORS = {
  INVITE_CODE_INVALID: 'inviteCode',
  GROUP_ARCHIVED: 'inviteCode',
  GROUP_ALREADY_MEMBER: 'inviteCode',
};

/** Boşluk/tire temizlenip büyük harfe çevrildikten sonra 8 karakterlik davet kodu alfabesine uymalı. */
function inviteCodeValidator(control: AbstractControl<string>): ValidationErrors | null {
  const code = normalizeInviteCode(control.value ?? '');
  if (!code || INVITE_CODE_PATTERN.test(code)) {
    return null;
  }
  return { message: 'Davet kodu 8 karakterdir (harf ve rakam; I, O, 0 ve 1 kullanılmaz)' };
}

/**
 * Kod ile gruba katılma penceresi (5.15). Kod büyük/küçük harf, boşluk ve tireden bağımsız kabul edilir;
 * sunucuya normalize edilmiş hali gider. Geçersiz kod, arşivli grup ve zaten üye hataları alan altında.
 */
@Component({
  selector: 'app-join-group-modal',
  imports: [FocusTrap, ReactiveFormsModule, FieldError],
  host: { '(document:keydown.escape)': 'cancel()' },
  templateUrl: './join-group-modal.html',
})
export class JoinGroupModal {
  private readonly fb = inject(FormBuilder).nonNullable;
  private readonly groups = inject(GroupsService);

  readonly joined = output<Group>();
  readonly closed = output<void>();

  protected readonly saving = signal(false);
  protected readonly formError = signal<string | null>(null);
  private readonly codeInput = viewChild<ElementRef<HTMLInputElement>>('codeInput');

  protected readonly form = this.fb.group({
    inviteCode: this.fb.control('', [Validators.required, inviteCodeValidator]),
  });

  constructor() {
    effect(() => this.codeInput()?.nativeElement.focus());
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

    this.saving.set(true);
    this.groups.join(normalizeInviteCode(this.form.controls.inviteCode.value)).subscribe({
      next: (group) => {
        this.saving.set(false);
        this.joined.emit(group);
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
