import { computed, inject, Injectable, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { AuthService } from '../../../core/auth/auth.service';
import { RemoteChangesService } from '../../../core/services/remote-changes.service';
import { onChange } from '../../../shared/signals/on-change';
import { GroupsService } from '../groups.service';

/**
 * Grup detayı ekranının paylaşılan durumu: grup ve üyeler. GroupDetailPage'in providers'ında tanımlıdır; her
 * grup sayfası kendi örneğini alır, sekmeler (çocuk rotalar) aynı örneği inject eder. Böylece sekme değiştirirken
 * grup ve üyeler tekrar yüklenmez, harcama eklenince tek reload() başlıktaki bakiyeyi de günceller.
 *
 * {@link version}: her reload() turunda bir artar. Sekmeler bunu {@link onChange} ile izleyip kendi kaynaklarını
 * tazeler; böylece "store + sekme listesi" ikilisini her yerde elle reload etmek gerekmez. Başka bir üye grupta
 * bir şey yapınca (RemoteChangesService) store kendiliğinden reload() eder: açık ekran ~30 sn içinde güncellenir.
 */
@Injectable()
export class GroupDetailStore {
  private readonly groups = inject(GroupsService);
  private readonly auth = inject(AuthService);
  private readonly remoteChanges = inject(RemoteChangesService);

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

  private readonly versionSignal = signal(0);
  /** Yenileme turu sayacı; sekmeler izler. Değerin kendisi anlamsızdır, yalnızca değişmesi önemlidir. */
  readonly version = this.versionSignal.asReadonly();

  constructor() {
    // Başkası grupta bir şey yaptı (okunmamış bildirim sayısı arttı): grubu ve açık sekmeyi tazele.
    // İlk değer atlanır: sayfa açılırken zaten yükleniyoruz.
    onChange(this.remoteChanges.version, () => this.reload());
  }

  /**
   * Harcama/ödeme/üye değişince: başlıktaki bakiyem, üye bakiyeleri ve açık sekmenin verisi değişir. Kaynak zaten
   * yükleniyorsa reload() bir şey yapmaz (aynı istek iki kez gitmez); hata durumundakini yeniden dener.
   */
  reload(): void {
    this.versionSignal.update((v) => v + 1);
    this.groupResource.reload();
    this.membersResource.reload();
  }
}
