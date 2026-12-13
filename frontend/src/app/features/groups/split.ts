/**
 * Pay editörünün canlı hesabı: backend SplitCalculator'ın (5.7) istemci tarafı aynası. Sunucu yine kendisi
 * hesaplar ve doğrular; bu dosya yalnızca kullanıcı kaydetmeden önce aynı sonucu görsün diye var.
 *
 * Para tam sayı KURUŞ, yüzde tam sayı BAZ PUAN (1 % = 100) olarak tutulur: 0,1 + 0,2 double'da
 * 0,30000000000000004'tür; kuruşlar float ile toplanırsa "toplam tutmuyor" hatası yanlış çıkar.
 */

export const PERCENT_SCALE = 100; // 33,33 % → 3333 baz puan
const FULL_PERCENT = 100 * PERCENT_SCALE;

/** "1.250,50" değil "1250,50" / "1250.5" / "1250": en fazla 2 ondalık, işaretsiz. */
const DECIMAL = /^\d{1,13}([.,]\d{1,2})?$/;

/** "12,5" → 1250 kuruş; boş → 0; geçersiz → null. */
export function parseCents(raw: string | null | undefined): number | null {
  const text = (raw ?? '').trim();
  if (!text) {
    return 0;
  }
  if (!DECIMAL.test(text)) {
    return null;
  }
  const [whole, fraction = ''] = text.replace(',', '.').split('.');
  return Number(whole) * 100 + Number(fraction.padEnd(2, '0'));
}

/** "33,33" → 3333 baz puan; 0–100 dışı ya da 2'den fazla ondalık → null; boş → 0. */
export function parsePercent(raw: string | null | undefined): number | null {
  const value = parseCents(raw); // aynı biçim: en fazla 2 ondalık
  return value === null || value > FULL_PERCENT ? null : value;
}

/** 1250 → "12.50" (backend'e giden biçim; BigDecimal olarak okunur). */
export function centsToDecimal(cents: number): string {
  const sign = cents < 0 ? '-' : '';
  const abs = Math.abs(cents);
  return `${sign}${Math.floor(abs / 100)}.${String(abs % 100).padStart(2, '0')}`;
}

/** Kuruşu (TL) sayıya çevirir; yalnızca MoneyPipe ile göstermek için. */
export function centsToNumber(cents: number): number {
  return cents / 100;
}

/** Artan kuruşu alacak kişinin sırası: ödeyen paylaşanlar arasındaysa o, değilse ilk kişi (backend ile aynı). */
function remainderIndex(userIds: readonly number[], payerId: number | null): number {
  const index = payerId === null ? -1 : userIds.indexOf(payerId);
  return index >= 0 ? index : 0;
}

/** EQUAL: tutar / kişi aşağı yuvarlanır, artan kuruş ödeyene. 100 ₺ / 3 → 33,33 + 33,33 + 33,34 (ödeyen). */
export function equalSplit(totalCents: number, userIds: readonly number[], payerId: number | null): Map<number, number> {
  const shares = new Map<number, number>();
  if (userIds.length === 0 || totalCents <= 0) {
    return shares;
  }
  const base = Math.floor(totalCents / userIds.length);
  const remainder = totalCents - base * userIds.length;
  const receiver = remainderIndex(userIds, payerId);
  userIds.forEach((id, i) => shares.set(id, base + (i === receiver ? remainder : 0)));
  return shares;
}

/** PERCENTAGE: her pay tutar × yüzde, aşağı yuvarlanır; kalan kuruş ödeyene. Yüzdeler toplamı 100 değilse boş. */
export function percentageSplit(
  totalCents: number,
  portions: readonly { userId: number; basisPoints: number }[],
  payerId: number | null,
): Map<number, number> {
  const shares = new Map<number, number>();
  const percentSum = portions.reduce((sum, p) => sum + p.basisPoints, 0);
  if (portions.length === 0 || totalCents <= 0 || percentSum !== FULL_PERCENT) {
    return shares;
  }
  let allocated = 0;
  for (const p of portions) {
    const share = Math.floor((totalCents * p.basisPoints) / FULL_PERCENT);
    shares.set(p.userId, share);
    allocated += share;
  }
  const receiver = portions[remainderIndex(portions.map((p) => p.userId), payerId)].userId;
  shares.set(receiver, shares.get(receiver)! + (totalCents - allocated));
  return shares;
}

/**
 * Editörün alt satırı: dağıtılan, kalan ve kaydetmeye izin. EXACT'te birim kuruş (kalan = tutar − paylar),
 * PERCENTAGE'de baz puan (kalan = 100 % − yüzdeler); EQUAL'de en az bir kişi seçilmesi yeter.
 */
export interface SplitStatus {
  unit: 'cents' | 'percent' | 'people';
  allocated: number;
  remaining: number;
  balanced: boolean;
}

export function exactStatus(totalCents: number, shareCents: readonly number[]): SplitStatus {
  const allocated = shareCents.reduce((a, b) => a + b, 0);
  const remaining = totalCents - allocated;
  return { unit: 'cents', allocated, remaining, balanced: totalCents > 0 && shareCents.length > 0 && remaining === 0 };
}

export function percentStatus(basisPoints: readonly number[]): SplitStatus {
  const allocated = basisPoints.reduce((a, b) => a + b, 0);
  const remaining = FULL_PERCENT - allocated;
  return { unit: 'percent', allocated, remaining, balanced: basisPoints.length > 0 && remaining === 0 };
}
