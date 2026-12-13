import { DatePipe, NgTemplateOutlet } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { EmptyState } from '../../../shared/components/empty-state/empty-state';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { BALANCE_CLASSES, BALANCE_LABELS, balanceTone, Group, Invitation } from '../group.models';
import { GroupsService } from '../groups.service';
import { GroupFormModal } from '../group-form-modal/group-form-modal';
import { JoinGroupModal } from '../join-group-modal/join-group-modal';

type OpenModal = 'create' | 'join' | null;

/**
 * Gruplar ekranı (plan §14.2 #10). Üstte bekleyen davetler (kabul / reddet), altında grup kartları: ad, üye
 * sayısı, rolüm ve bu gruptaki bakiyem (yeşil alacak, kırmızı borç). Arşivlenmiş gruplar ayrı ve soluk.
 * Kart, grup detayına gider (5.16).
 */
@Component({
  selector: 'app-groups-page',
  imports: [DatePipe, NgTemplateOutlet, RouterLink, MoneyPipe, EmptyState, GroupFormModal, JoinGroupModal],
  templateUrl: './groups-page.html',
  styles: `
    .group-card { transition: box-shadow 0.15s ease, transform 0.15s ease; }
    .group-card:hover { box-shadow: var(--bs-box-shadow-sm); transform: translateY(-1px); }
    .group-card:has(.stretched-link:focus-visible) { outline: 2px solid var(--bs-primary); outline-offset: 2px; }
  `,
})
export class GroupsPage {
  private readonly groupsService = inject(GroupsService);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);

  // ---------- veri ----------

  private readonly groupsResource = rxResource({ stream: () => this.groupsService.myGroups() });
  /** Davetler grupları bekletmez: ayrı istek, hata verirse bölüm gizlenir (hata toast'ını interceptor gösterir). */
  private readonly invitationsResource = rxResource({ stream: () => this.groupsService.myInvitations() });

  protected readonly loaded = computed(() => this.groupsResource.hasValue());
  protected readonly loading = this.groupsResource.isLoading;
  protected readonly loadFailed = computed(() => this.groupsResource.status() === 'error');
  private readonly groups = computed(() => (this.groupsResource.hasValue() ? this.groupsResource.value() : []));
  protected readonly activeGroups = computed(() => this.groups().filter((g) => g.status === 'ACTIVE'));
  protected readonly archivedGroups = computed(() => this.groups().filter((g) => g.status === 'ARCHIVED'));
  protected readonly invitations = computed(() =>
    this.invitationsResource.hasValue() ? this.invitationsResource.value() : [],
  );
  protected readonly empty = computed(() => this.loaded() && this.groups().length === 0);

  // ---------- durum ----------

  protected readonly modal = signal<OpenModal>(null);
  /** Yanıtlanmakta olan davet: o kartın butonları kilitlenir (çift tıklama iki istek göndermesin). */
  protected readonly busyInvitationId = signal<number | null>(null);

  protected tone(group: Group) {
    return balanceTone(group.myBalance);
  }

  protected balanceLabel(group: Group): string {
    return BALANCE_LABELS[this.tone(group)];
  }

  protected balanceClass(group: Group): string {
    return BALANCE_CLASSES[this.tone(group)];
  }

  protected retry(): void {
    this.groupsResource.reload();
  }

  protected onCreated(group: Group): void {
    this.modal.set(null);
    this.toast.success(`"${group.name}" grubu oluşturuldu`,
      group.inviteCode ? `Davet kodu: ${group.inviteCode}. Üyeler bu kodla katılabilir.` : undefined);
    this.groupsResource.reload();
  }

  protected onJoined(group: Group): void {
    this.modal.set(null);
    this.toast.success(`"${group.name}" grubuna katıldın`);
    this.reloadAll();
  }

  protected accept(invitation: Invitation): void {
    if (this.busyInvitationId() !== null) {
      return;
    }
    this.busyInvitationId.set(invitation.id);
    this.groupsService.acceptInvitation(invitation.id).subscribe({
      next: (group) => {
        this.busyInvitationId.set(null);
        this.toast.success(`"${group.name}" grubuna katıldın`);
        this.reloadAll();
      },
      // Süresi dolmuş / yanıtlanmış davet: hata toast'ı gösterildi; liste güncellensin ki davet kaybolsun
      error: () => {
        this.busyInvitationId.set(null);
        this.invitationsResource.reload();
      },
    });
  }

  protected async reject(invitation: Invitation): Promise<void> {
    if (this.busyInvitationId() !== null) {
      return;
    }
    const ok = await this.confirm.ask({
      title: 'Davet reddedilsin mi?',
      message: `${invitation.inviterName} seni "${invitation.groupName}" grubuna davet etti. Reddedersen gruba ancak yeni bir davet ya da davet koduyla katılabilirsin.`,
      confirmText: 'Reddet',
      danger: true,
    });
    if (!ok) {
      return;
    }
    this.busyInvitationId.set(invitation.id);
    this.groupsService.rejectInvitation(invitation.id).subscribe({
      next: () => {
        this.busyInvitationId.set(null);
        this.toast.info('Davet reddedildi');
        this.invitationsResource.reload();
      },
      error: () => {
        this.busyInvitationId.set(null);
        this.invitationsResource.reload();
      },
    });
  }

  private reloadAll(): void {
    this.groupsResource.reload();
    this.invitationsResource.reload();
  }
}
