import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { Observable } from 'rxjs';
import { ConfirmService } from '../../../core/services/confirm.service';
import { RemoteChangesService } from '../../../core/services/remote-changes.service';
import { ToastService } from '../../../core/services/toast.service';
import { FieldError } from '../../../shared/forms/field-error';
import { applyServerErrors } from '../../../shared/forms/server-errors';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { onChange } from '../../../shared/signals/on-change';
import { GroupDetailStore } from '../group-detail/group-detail.store';
import { GroupFormModal } from '../group-form-modal/group-form-modal';
import { BALANCE_CLASSES, balanceTone, Member } from '../group.models';
import { GroupsService } from '../groups.service';

/** Davetle ilgili sunucu hataları e-posta alanının altında. */
const INVITE_FIELD_ERRORS = {
  GROUP_ALREADY_MEMBER: 'email',
  INVITATION_ALREADY_PENDING: 'email',
};

/**
 * Grup detayı › Üyeler sekmesi (5.18). Herkes üye listesini ve bakiyeleri görür, gruptan ayrılabilir.
 * OWNER'a ek olarak: davet kodu (kopyala/yenile), e-postayla davet, bekleyen davetler (iptal), üye çıkarma,
 * sahiplik devri, grubu düzenleme ve arşivleme. Bakiye kuralları backend'de; burada yalnızca düğmeler
 * baştan pasif yapılıp nedeni yazılır (bakiyesi 0 olmayan üye çıkarılamaz vb.).
 */
@Component({
  selector: 'app-members-tab',
  imports: [ReactiveFormsModule, DatePipe, MoneyPipe, FieldError, GroupFormModal],
  templateUrl: './members-tab.html',
  styles: `
    .member-info { flex: 1; min-width: 0; }
    .avatar { width: 40px; height: 40px; border-radius: 50%; display: grid; place-items: center; font-weight: 600; }
    .invite-code { font-family: var(--bs-font-monospace); letter-spacing: .2em; font-size: 1.25rem; }
  `,
})
export class MembersTab {
  protected readonly store = inject(GroupDetailStore);
  private readonly groups = inject(GroupsService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder).nonNullable;

  protected readonly group = this.store.group;
  protected readonly members = this.store.members;
  protected readonly me = this.store.myUserId;
  /** Yönetim bölümleri: OWNER ve grup aktif. */
  protected readonly canManage = computed(() => this.store.isOwner() && !this.store.readOnly());
  protected readonly currency = computed(() => this.group()?.currency ?? 'TRY');
  protected readonly tone = balanceTone;
  protected readonly toneClass = BALANCE_CLASSES;

  private readonly invitationsResource = rxResource({
    params: () => (this.canManage() ? (this.store.groupId() ?? undefined) : undefined),
    stream: ({ params }) => this.groups.groupInvitations(params),
    defaultValue: [],
  });
  protected readonly invitations = computed(() =>
    this.invitationsResource.hasValue() ? this.invitationsResource.value() : [],
  );

  protected readonly myBalance = computed(() => this.members().find((m) => m.userId === this.me())?.balance ?? 0);
  /** Ayrılamama nedeni; null: ayrılabilir. */
  protected readonly leaveBlocker = computed(() => {
    if (this.store.isOwner()) {
      return 'Sahip olarak ayrılmadan önce sahipliği başka bir üyeye devretmelisin.';
    }
    if (balanceTone(this.myBalance()) !== 'settled') {
      return 'Ayrılmak için bu gruptaki bakiyenin 0 olması gerekir.';
    }
    return null;
  });

  protected readonly inviteForm = this.fb.group({
    email: this.fb.control('', [Validators.required, Validators.email, Validators.maxLength(255)]),
  });
  protected readonly inviting = signal(false);
  protected readonly inviteError = signal<string | null>(null);
  /** İşlem süren üye/davet: düğmeleri pasif. */
  protected readonly busy = signal(false);
  protected readonly editing = signal(false);

  constructor() {
    // Üyeler ve bakiyeler store'dan gelir (store uzaktan değişiklikte kendini tazeler). Davetleri ise yalnızca
    // başkası değiştirebilir (davet edilen katılınca bekleyen davet düşer); bu yüzden store.version'a değil
    // doğrudan uzaktan değişikliğe bağlı: sahibin kendi işlemleri (üye çıkarma, kod yenileme…) davetleri boşuna
    // yeniden istemesin. OWNER değilse kaynak 'idle', reload() bir şey yapmaz.
    onChange(inject(RemoteChangesService).version, () => this.invitationsResource.reload());
  }

  protected initials(name: string): string {
    return name
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((part) => part[0].toLocaleUpperCase('tr-TR'))
      .join('');
  }

  protected isSettled(member: Member): boolean {
    return balanceTone(member.balance) === 'settled';
  }

  // ---------- davet ----------

  protected async copyCode(): Promise<void> {
    const code = this.group()?.inviteCode;
    if (!code) {
      return;
    }
    try {
      await navigator.clipboard.writeText(code);
      this.toast.success('Davet kodu kopyalandı', code);
    } catch {
      // Panoya erişim yoksa (izin, http) kod ekranda seçilebilir durumda zaten
      this.toast.warning('Kopyalanamadı', 'Kodu seçip elle kopyalayabilirsin.');
    }
  }

  protected async regenerateCode(): Promise<void> {
    const groupId = this.store.groupId();
    const ok = await this.confirm.ask({
      title: 'Davet kodu yenilensin mi?',
      message: 'Eski kod hemen geçersiz olur; onu paylaştığın kişiler yeni kodla katılmalı.',
      confirmText: 'Yenile',
    });
    if (!ok || groupId === null) {
      return;
    }
    this.run(this.groups.regenerateInviteCode(groupId), () => this.toast.success('Davet kodu yenilendi'));
  }

  protected invite(): void {
    const groupId = this.store.groupId();
    if (this.inviting() || groupId === null) {
      return;
    }
    this.inviteError.set(null);
    if (this.inviteForm.invalid) {
      this.inviteForm.markAllAsTouched();
      return;
    }
    const email = this.inviteForm.controls.email.value.trim();
    this.inviting.set(true);
    this.groups.invite(groupId, email).subscribe({
      next: (invitation) => {
        this.inviting.set(false);
        this.inviteForm.reset();
        this.toast.success(
          'Davet gönderildi',
          invitation.registered ? `${email} davetlerinde görecek.` : `${email} kayıt olunca davetlerinde görecek.`,
        );
        this.invitationsResource.reload();
      },
      error: (error: unknown) => {
        this.inviting.set(false);
        this.inviteError.set(applyServerErrors(this.inviteForm, error, INVITE_FIELD_ERRORS));
      },
    });
  }

  protected async cancelInvitation(id: number, email: string): Promise<void> {
    const groupId = this.store.groupId();
    const ok = await this.confirm.ask({
      title: 'Davet iptal edilsin mi?',
      message: `${email} adresine gönderilen davet geçersiz olacak.`,
      confirmText: 'İptal et',
      danger: true,
    });
    if (!ok || groupId === null) {
      return;
    }
    this.run(this.groups.cancelInvitation(groupId, id), () => {
      this.toast.success('Davet iptal edildi');
      this.invitationsResource.reload();
    }, false);
  }

  // ---------- üyeler ----------

  protected async removeMember(member: Member): Promise<void> {
    const groupId = this.store.groupId();
    const ok = await this.confirm.ask({
      title: 'Üye çıkarılsın mı?',
      message: `${member.displayName} gruptan çıkarılacak. Geçmiş harcamalardaki payları kayıtlı kalır.`,
      confirmText: 'Çıkar',
      danger: true,
    });
    if (!ok || groupId === null) {
      return;
    }
    this.run(this.groups.removeMember(groupId, member.userId), () =>
      this.toast.success('Üye çıkarıldı', member.displayName),
    );
  }

  protected async transferOwnership(member: Member): Promise<void> {
    const groupId = this.store.groupId();
    const ok = await this.confirm.ask({
      title: 'Sahiplik devredilsin mi?',
      message: `Grubun yeni sahibi ${member.displayName} olacak. Sen normal üye olursun; davet, üye çıkarma ve arşivleme yetkilerin kalkar.`,
      confirmText: 'Devret',
      danger: true,
    });
    if (!ok || groupId === null) {
      return;
    }
    this.run(this.groups.transferOwnership(groupId, member.userId), () =>
      this.toast.success('Sahiplik devredildi', `Grubun yeni sahibi: ${member.displayName}`),
    );
  }

  protected async leave(): Promise<void> {
    const groupId = this.store.groupId();
    const ok = await this.confirm.ask({
      title: 'Gruptan ayrılmak istiyor musun?',
      message: `"${this.group()?.name}" grubundan ayrılacaksın. Tekrar katılmak için yeni bir davet gerekir.`,
      confirmText: 'Ayrıl',
      danger: true,
    });
    if (!ok || groupId === null) {
      return;
    }
    this.busy.set(true);
    this.groups.leave(groupId).subscribe({
      next: () => {
        this.busy.set(false);
        this.toast.success('Gruptan ayrıldın');
        void this.router.navigate(['/groups']);
      },
      error: () => this.busy.set(false),
    });
  }

  // ---------- grup ayarları ----------

  protected onEdited(): void {
    this.editing.set(false);
    this.toast.success('Grup güncellendi');
    this.store.reload();
  }

  protected async archive(): Promise<void> {
    const groupId = this.store.groupId();
    const ok = await this.confirm.ask({
      title: 'Grup arşivlensin mi?',
      message: 'Grup salt okunur olur: harcama, ödeme ve üye değişikliği yapılamaz; geçmiş görüntülenebilir. '
        + 'Bekleyen davetler iptal edilir. Tüm bakiyeler 0 olmalı.',
      confirmText: 'Arşivle',
      danger: true,
    });
    if (!ok || groupId === null) {
      return;
    }
    this.run(this.groups.archive(groupId), () => this.toast.success('Grup arşivlendi'));
  }

  /**
   * Ortak akış: düğmeler pasif → istek → başarıda mesaj + grup/üyeler yenilenir. Hata mesajını (ör. 422
   * GROUP_BALANCE_NOT_ZERO) genel hata interceptor'ı toast olarak gösterir.
   */
  private run<T>(call: Observable<T>, done: () => void, reloadStore = true): void {
    this.busy.set(true);
    call.subscribe({
      next: () => {
        this.busy.set(false);
        done();
        if (reloadStore) {
          this.store.reload();
        }
      },
      error: () => this.busy.set(false),
    });
  }
}
