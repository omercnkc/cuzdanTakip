import { Role, User, UserStatus } from '../../core/auth/auth.models';
import { TransactionType } from '../transactions/transaction.models';

/**
 * Yönetim paneli sözleşmeleri (auth-service /api/admin/**, budget-service /api/admin/categories).
 * Gizlilik kuralı (plan §13.2): burada hiçbir kullanıcının işlem tutarı ya da grup harcaması yok; yalnızca
 * toplu sayılar ve hesap bilgileri.
 */

/** GET /api/admin/dashboard. budget veya group servisi kapalıysa o bölümün alanları null gelir. */
export interface AdminDashboard {
  users: { total: number; active: number; banned: number; newThisMonth: number };
  budget: { totalTransactions: number | null; activeSubscriptions: number | null; monthlyTransactions: number | null };
  groups: { total: number | null; active: number | null; totalExpenses: number | null };
}

/** GET /api/admin/users/registrations: "2026-12" ayı ve o ay kayıt olan kullanıcı sayısı. */
export interface MonthlyCount {
  month: string;
  count: number;
}

/** Admin listesindeki kullanıcı: UserResponse ile aynı (finansal veri yok). */
export type AdminUser = User;

export interface Announcement {
  id: number;
  title: string;
  message: string;
  createdBy: number;
  createdByName: string | null;
  createdAt: string;
}

export interface AnnouncementRequest {
  title: string;
  message: string;
}

/** Backend AnnouncementRequest @Size sınırları. */
export const ANNOUNCEMENT_TITLE_MAX = 150;
export const ANNOUNCEMENT_MESSAGE_MAX = 500;

/**
 * Sistem kategorisi. deletable=false: uygulama kodu bu kategoriye dayanıyor (ör. Grup Harcaması), silinemez.
 * active=false: silinmiş ama geçmiş kayıtlarda kullanıldığı için pasifleştirilmiş.
 */
export interface AdminCategory {
  id: number;
  code: string | null;
  name: string;
  type: TransactionType;
  icon: string;
  color: string;
  active: boolean;
  deletable: boolean;
}

export const ROLES: readonly Role[] = ['USER', 'ADMIN'];
export const USER_STATUSES: readonly UserStatus[] = ['ACTIVE', 'BANNED', 'PASSIVE'];

export const ROLE_LABELS: Record<Role, string> = { USER: 'Kullanıcı', ADMIN: 'Yönetici' };

export const STATUS_META: Record<UserStatus, { label: string; tone: string }> = {
  ACTIVE: { label: 'Aktif', tone: 'success' },
  BANNED: { label: 'Engelli', tone: 'danger' },
  PASSIVE: { label: 'Hesabı kapalı', tone: 'secondary' },
};

/** Admin kullanıcı listesinde sıralanabilen alanlar (backend AdminUserService.SORTABLE ile aynı). */
export const USER_SORTABLE = ['createdAt', 'email', 'firstName', 'lastName', 'lastLoginAt'] as const;
