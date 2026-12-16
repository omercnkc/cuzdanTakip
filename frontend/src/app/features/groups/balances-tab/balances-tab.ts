import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { HttpParams } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { MoneyPipe } from '../../../shared/pipes/money.pipe';
import { onChange } from '../../../shared/signals/on-change';
import { GroupDetailStore } from '../group-detail/group-detail.store';
import { balanceTone, BALANCE_CLASSES, Transfer } from '../group.models';
import { GroupsService } from '../groups.service';
import { SettlementFormModal } from '../settlement-form-modal/settlement-form-modal';

/** Onay bekleyenler tek sayfada gelsin: grupta aynı anda bundan fazla bekleyen ödeme beklenmez. */
const PENDING_PARAMS = new HttpParams().set('status', 'PENDING').set('size', 100);

/**
 * Grup detayı › Bakiyeler sekmesi (5.17): "kim kime ne kadar" (borç sadeleştirme) ve üye bakiyeleri.
 * Borçlu olduğum satırda "Ödeme yap" açılır; onay bekleyen ödemeler bakiyeye henüz işlenmediği için
 * ayrıca gösterilir (yoksa kullanıcı "ödedim ama borcum düşmedi" diye şaşırır).
 */
@Component({
  selector: 'app-balances-tab',
  imports: [RouterLink, MoneyPipe, SettlementFormModal],
  templateUrl: './balances-tab.html',
  styles: `
    .balance-bar { height: 6px; border-radius: 3px; }
  `,
})
export class BalancesTab {
  protected readonly store = inject(GroupDetailStore);
  private readonly groups = inject(GroupsService);

  private readonly balancesResource = rxResource({
    params: () => this.store.groupId() ?? undefined,
    stream: ({ params }) => this.groups.balances(params),
  });
  private readonly transfersResource = rxResource({
    params: () => this.store.groupId() ?? undefined,
    stream: ({ params }) => this.groups.transfers(params),
  });
  private readonly pendingResource = rxResource({
    params: () => this.store.groupId() ?? undefined,
    stream: ({ params }) => this.groups.settlements(params, PENDING_PARAMS),
  });

  protected readonly balances = computed(() => (this.balancesResource.hasValue() ? this.balancesResource.value() : null));
  protected readonly transfers = computed(() => (this.transfersResource.hasValue() ? this.transfersResource.value() : null));
  protected readonly pending = computed(() => (this.pendingResource.hasValue() ? this.pendingResource.value().content : []));
  protected readonly loadFailed = computed(
    () => this.balancesResource.status() === 'error' || this.transfersResource.status() === 'error',
  );

  protected readonly currency = computed(() => this.store.group()?.currency ?? 'TRY');
  protected readonly me = this.store.myUserId;
  /** Çubuk uzunluğu en büyük |bakiye|'ye göre oranlanır. */
  protected readonly maxAbs = computed(() => Math.max(0, ...(this.balances() ?? []).map((b) => Math.abs(b.balance))));
  protected readonly myBalance = computed(() => this.balances()?.find((b) => b.userId === this.me())?.balance ?? 0);
  protected readonly canPay = computed(() => !this.store.readOnly() && balanceTone(this.myBalance()) === 'owed');
  protected readonly myPendingOut = computed(() => this.pending().filter((s) => s.fromUserId === this.me()));
  protected readonly awaitingMe = computed(() => this.pending().filter((s) => s.canRespond).length);

  protected readonly tone = balanceTone;
  protected readonly toneClass = BALANCE_CLASSES;

  /** undefined: kapalı · null: alıcı seçilmeden · Transfer: o satırdan (alıcı + tutar dolu) */
  protected readonly paying = signal<Transfer | null | undefined>(undefined);

  constructor() {
    // Store yenilenince (kendi işlemim ya da başka üyenin işlemi) bu sekmenin üç kaynağı da tazelenir
    onChange(this.store.version, () => {
      this.balancesResource.reload();
      this.transfersResource.reload();
      this.pendingResource.reload();
    });
    // Sekme açılınca başlıktaki "bakiyem" de taze olsun: sekme değiştirmek sekmeyi yeniden yaratır ama store'u
    // değil. Çift istek olmaz: (1) bu sekmenin kaynakları henüz ilk yüklemede ('loading'), reload() onlarda bir şey
    // yapmaz; ayrıca onChange ilk değeri atlar ve ilk çalışması bu artıştan sonradır. (2) Sayfa doğrudan bu
    // sekmeyle açıldıysa store da ilk yüklemededir, onun reload()'u da boşa düşer.
    this.store.reload();
  }

  protected barWidth(balance: number): string {
    const max = this.maxAbs();
    return max === 0 ? '0%' : `${Math.max(2, (Math.abs(balance) / max) * 100)}%`;
  }

  protected retry(): void {
    this.reload();
  }

  protected onPaid(): void {
    this.paying.set(undefined);
    // Bakiye onaya kadar değişmez; ama "onay bekleyen" listesi ve en fazla tutar değişti
    this.pendingResource.reload();
  }

  /** Store turu: başlık + üyeler + (onChange ile) bu sekmenin kaynakları; hata veren kaynak yeniden denenir. */
  private reload(): void {
    this.store.reload();
  }
}
