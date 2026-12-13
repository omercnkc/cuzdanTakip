/** group-service grup ve davet DTO'larının karşılıkları (GroupResponse, InvitationResponse, istekler). */

export type GroupStatus = 'ACTIVE' | 'ARCHIVED';
export type MemberRole = 'OWNER' | 'MEMBER';
export type InvitationStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'CANCELLED' | 'EXPIRED';

export interface Group {
  id: number;
  name: string;
  description: string | null;
  status: GroupStatus;
  currency: string;
  ownerId: number;
  myRole: MemberRole;
  memberCount: number;
  /** Pozitif: gruptan alacaklıyım; negatif: borçluyum; 0: ödeşik. */
  myBalance: number;
  /** Yalnızca OWNER'a dolu gelir. */
  inviteCode: string | null;
  createdAt: string;
}

export interface GroupRequest {
  name: string;
  description: string | null;
}

export interface Invitation {
  id: number;
  groupId: number;
  groupName: string;
  inviterName: string;
  inviteeEmail: string;
  registered: boolean;
  status: InvitationStatus;
  expiresAt: string;
  createdAt: string;
}

/** Bakiyenin anlamı: renk (gelir yeşili / gider kırmızısı) ve metin buradan gelir. */
export type BalanceTone = 'receivable' | 'owed' | 'settled';

/** Kuruş altı farklar (ör. 0.001) ödeşik sayılır; backend tutarları 2 ondalıkla gönderir. */
export function balanceTone(balance: number): BalanceTone {
  if (balance >= 0.005) {
    return 'receivable';
  }
  return balance <= -0.005 ? 'owed' : 'settled';
}

export const BALANCE_LABELS: Record<BalanceTone, string> = {
  receivable: 'Alacaklısın',
  owed: 'Borçlusun',
  settled: 'Ödeşiksin',
};

export const BALANCE_CLASSES: Record<BalanceTone, string> = {
  receivable: 'text-income',
  owed: 'text-expense',
  settled: 'text-body-secondary',
};

/** Davet kodu alfabesi (group-service InviteCodeGenerator): karışan I, O, 0, 1 yok; 8 karakter. */
export const INVITE_CODE_PATTERN = /^[A-HJ-NP-Z2-9]{8}$/;

/** Kullanıcının yazdığı kodu sunucunun beklediği biçime getirir: boşluk ve tireler atılır, büyük harf. */
export function normalizeInviteCode(value: string): string {
  return value.replace(/[\s-]/g, '').toUpperCase();
}
