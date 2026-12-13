import { computed, inject, Injectable, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { AuthService } from '../../../core/auth/auth.service';
import { GroupsService } from '../groups.service';

/**
 * Grup detayı ekranının paylaşılan durumu: grup ve üyeler. GroupDetailPage'in providers'ında tanımlıdır; her
 * grup sayfası kendi örneğini alır, sekmeler (çocuk rotalar) aynı örneği inject eder. Böylece sekme değiştirirken
 * grup ve üyeler tekrar yüklenmez, harcama eklenince tek reload() başlıktaki bakiyeyi de günceller.
 */
@Injectable()
export class GroupDetailStore {
  private readonly groups = inject(GroupsService);
  private readonly auth = inject(AuthService);

  /** Kabuk sayfa route param'ından yazar. */
  readonly groupId = signal<number | null>(null);

  private readonly groupResource = rxResource({
    params: () => this.groupId() ?? undefined,
    stream: ({ params }) => this.groups.detail(params),
  });
  private readonly membersResource = rxResource({
    params: () => this.groupId() ?? undefined,
    stream: ({ params }) => this.groups.members(params),
    defaultValue: [],
  });

  readonly group = computed(() => (this.groupResource.hasValue() ? this.groupResource.value() : null));
  readonly groupError = this.groupResource.error;
  readonly members = computed(() => (this.membersResource.hasValue() ? this.membersResource.value() : []));
  readonly myUserId = computed(() => this.auth.currentUser()?.id ?? null);
  readonly isOwner = computed(() => this.group()?.myRole === 'OWNER');
  /** Arşivli grupta harcama eklenemez/düzenlenemez (backend 409 GROUP_ARCHIVED). */
  readonly readOnly = computed(() => this.group()?.status === 'ARCHIVED');

  /** Harcama eklenince/silinince: başlıktaki bakiyem ve üye bakiyeleri değişir. */
  reload(): void {
    this.groupResource.reload();
    this.membersResource.reload();
  }
}
