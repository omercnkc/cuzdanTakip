/**
 * Kategori ikon ve renk seçenekleri. V2__seed_system_categories.sql'deki ikonlar/renkler de listededir:
 * kullanıcı kategorileri sistem kategorileriyle aynı görsel dili kullanır.
 * İkonlar bootstrap-icons'ta var olmalı (category-options.spec.ts kontrol eder).
 */
export interface IconOption {
  icon: string;
  label: string;
}

export const CATEGORY_ICONS: readonly IconOption[] = [
  { icon: 'bi-cart', label: 'Alışveriş sepeti' },
  { icon: 'bi-basket', label: 'Sepet' },
  { icon: 'bi-bag', label: 'Çanta' },
  { icon: 'bi-cup-hot', label: 'Kahve' },
  { icon: 'bi-egg-fried', label: 'Yemek' },
  { icon: 'bi-house', label: 'Ev' },
  { icon: 'bi-lightning-charge', label: 'Elektrik' },
  { icon: 'bi-droplet', label: 'Su' },
  { icon: 'bi-fire', label: 'Doğalgaz' },
  { icon: 'bi-wifi', label: 'İnternet' },
  { icon: 'bi-phone', label: 'Telefon' },
  { icon: 'bi-receipt', label: 'Fatura' },
  { icon: 'bi-bus-front', label: 'Otobüs' },
  { icon: 'bi-car-front', label: 'Araba' },
  { icon: 'bi-fuel-pump', label: 'Yakıt' },
  { icon: 'bi-train-front', label: 'Tren' },
  { icon: 'bi-airplane', label: 'Uçak' },
  { icon: 'bi-bicycle', label: 'Bisiklet' },
  { icon: 'bi-heart-pulse', label: 'Sağlık' },
  { icon: 'bi-capsule', label: 'İlaç' },
  { icon: 'bi-controller', label: 'Oyun' },
  { icon: 'bi-film', label: 'Sinema' },
  { icon: 'bi-music-note-beamed', label: 'Müzik' },
  { icon: 'bi-tv', label: 'Televizyon' },
  { icon: 'bi-arrow-repeat', label: 'Abonelik' },
  { icon: 'bi-book', label: 'Kitap' },
  { icon: 'bi-mortarboard', label: 'Eğitim' },
  { icon: 'bi-brush', label: 'Hobi' },
  { icon: 'bi-scissors', label: 'Kişisel bakım' },
  { icon: 'bi-gift', label: 'Hediye' },
  { icon: 'bi-people', label: 'Grup' },
  { icon: 'bi-person-heart', label: 'Aile' },
  { icon: 'bi-tree', label: 'Doğa' },
  { icon: 'bi-globe', label: 'Seyahat' },
  { icon: 'bi-cash-stack', label: 'Nakit' },
  { icon: 'bi-cash-coin', label: 'Para' },
  { icon: 'bi-wallet2', label: 'Cüzdan' },
  { icon: 'bi-piggy-bank', label: 'Birikim' },
  { icon: 'bi-bank', label: 'Banka' },
  { icon: 'bi-credit-card', label: 'Kredi kartı' },
  { icon: 'bi-briefcase', label: 'İş' },
  { icon: 'bi-graph-up-arrow', label: 'Yatırım' },
  { icon: 'bi-plus-circle', label: 'Ek gelir' },
  { icon: 'bi-star', label: 'Yıldız' },
  { icon: 'bi-tag', label: 'Etiket' },
  { icon: 'bi-three-dots', label: 'Diğer' },
];

/** Hazır renkler (büyük harf: backend rengi büyük harfle saklar, eşleşme kolay olsun). */
export const CATEGORY_COLORS: readonly string[] = [
  '#EF4444', '#F97316', '#EAB308', '#22C55E', '#16A34A', '#14B8A6',
  '#0EA5E9', '#6366F1', '#8B5CF6', '#EC4899', '#78716C', '#64748B',
];

/** Backend CategoryRules ile aynı. */
export const CATEGORY_NAME_MAX = 50;
export const ICON_PATTERN = /^bi-[a-z0-9]+(-[a-z0-9]+)*$/;
export const COLOR_PATTERN = /^#[0-9A-Fa-f]{6}$/;
