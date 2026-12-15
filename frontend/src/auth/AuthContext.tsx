import { QueryClient } from '@tanstack/react-query';
import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react';
import { authApi, type Me } from '../api/auth';
import { getToken, setToken } from '../api/client';

/**
 * Auth context: session token + current user with permission helpers.
 * Permission checks here are UX only — the server enforces authorization.
 */
interface AuthContextValue {
  me: Me | null;
  loading: boolean;
  hasPermission: (code: string) => boolean;
  hasAnyPermission: (codes: string[]) => boolean;
  refresh: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue>({
  me: null,
  loading: true,
  hasPermission: () => false,
  hasAnyPermission: () => false,
  refresh: async () => undefined,
});

export function AuthProvider({ children, queryClient }: { children: ReactNode; queryClient: QueryClient }) {
  const [me, setMe] = useState<Me | null>(null);
  const [loading, setLoading] = useState<boolean>(Boolean(getToken()));

  const refresh = useCallback(async () => {
    if (!getToken()) {
      setMe(null);
      setLoading(false);
      return;
    }
    setLoading(true);
    try {
      const user = await authApi.me();
      setMe(user);
    } catch {
      setToken(null);
      setMe(null);
      queryClient.clear();
    } finally {
      setLoading(false);
    }
  }, [queryClient]);

  // initial load
  useMemo(() => { void refresh(); }, [refresh]);

  const hasPermission = useCallback(
    (code: string) => Boolean(me && (me.superAdmin || me.permissions.includes(code))),
    [me],
  );
  const hasAnyPermission = useCallback(
    (codes: string[]) => Boolean(me && (me.superAdmin || codes.some((c) => me.permissions.includes(c)))),
    [me],
  );

  return (
    <AuthContext.Provider value={{ me, loading, hasPermission, hasAnyPermission, refresh }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth(): AuthContextValue {
  return useContext(AuthContext);
}
