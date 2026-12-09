/** Backend auth-service sözleşmeleri (UserResponse, LoginResponse, RegisterRequest, LoginRequest). */
export type Role = 'USER' | 'ADMIN';
export type UserStatus = 'ACTIVE' | 'PASSIVE' | 'BANNED';

export interface User {
  id: number;
  email: string;
  firstName: string;
  lastName: string;
  role: Role;
  status: UserStatus;
  defaultCurrency: string;
  lastLoginAt: string | null;
  createdAt: string;
}

export interface LoginResponse {
  accessToken: string;
  /** Access token ömrü (saniye) */
  expiresIn: number;
  user: User;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface RegisterRequest {
  firstName: string;
  lastName: string;
  email: string;
  password: string;
}
