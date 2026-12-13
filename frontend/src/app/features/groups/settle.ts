import { MemberBalance, Settlement } from './group.models';

/** API'den gelen TL tutarını kuruşa çevirir (0.1 + 0.2 sorununa karşı yuvarlayarak). */
export const toCents = (amount: number): number => Math.round(amount * 100);

/**
 * "Ödeme yap"ta girilebilecek en yüksek tutar (kuruş); backend SettlementService ile aynı kural:
 *   kalan borcum  = |bakiyem|         − onay bekleyen gönderdiklerim
 *   kalan alacağı = alıcının bakiyesi − ona gelen onay bekleyenler
 *   en fazla      = min(kalan borcum, kalan alacağı)
 * Borçlu değilsem ya da alıcı alacaklı değilse 0.
 */
export function maxPayable(
  myUserId: number,
  toUserId: number,
  balances: readonly MemberBalance[],
  pending: readonly Settlement[],
): number {
  const balanceOf = (id: number) => toCents(balances.find((b) => b.userId === id)?.balance ?? 0);
  const pendingSum = (match: (s: Settlement) => boolean) =>
    pending.filter((s) => s.status === 'PENDING' && match(s)).reduce((sum, s) => sum + toCents(s.amount), 0);

  const myDebt = -balanceOf(myUserId) - pendingSum((s) => s.fromUserId === myUserId);
  const theirCredit = balanceOf(toUserId) - pendingSum((s) => s.toUserId === toUserId);
  return Math.max(0, Math.min(myDebt, theirCredit));
}
