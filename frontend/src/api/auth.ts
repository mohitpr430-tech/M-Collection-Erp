import { get, post, put, setToken, getToken } from './client';

export interface Me {
  id: string;
  email: string;
  fullName: string;
  phone?: string;
  mustChangePassword: boolean;
  superAdmin: boolean;
  roles: string[];
  permissions: string[];
}

export interface LoginResponse {
  token: string;
  expiresAt: string;
  user: { id: string; email: string; fullName: string; mustChangePassword: boolean; roles: string[]; permissions: string[] };
}

export const authApi = {
  async login(email: string, password: string, rememberMe: boolean): Promise<LoginResponse> {
    const res = await post<LoginResponse>('/auth/login', { email, password, rememberMe });
    setToken(res.token);
    return res;
  },
  async logout(): Promise<void> {
    if (getToken()) {
      try { await post('/auth/logout'); } catch { /* session already gone */ }
    }
    setToken(null);
  },
  me(): Promise<Me> {
    return get<Me>('/auth/me');
  },
  forgotPassword(email: string): Promise<{ message: string }> {
    return post('/auth/forgot-password', { email });
  },
  resetPassword(token: string, newPassword: string): Promise<{ message: string }> {
    return post('/auth/reset-password', { token, newPassword });
  },
  changePassword(currentPassword: string, newPassword: string): Promise<{ message: string }> {
    return post('/auth/change-password', { currentPassword, newPassword });
  },
  updateProfile(fullName: string, phone: string): Promise<Me> {
    return put('/auth/profile', { fullName, phone: phone || undefined });
  },
};
