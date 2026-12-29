"use client";

import React, { createContext, useCallback, useContext, useEffect, useState } from "react";
import { api, getAccessToken, setAccessToken, setTenantSlug } from "./api";
import type { AuthResponse, TenantSummary, UserSummary } from "./types";

interface AuthContextValue {
  user: UserSummary | null;
  tenant: TenantSummary | null;
  isAuthenticated: boolean;
  isHydrating: boolean;
  applySession: (auth: AuthResponse) => void;
  logout: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<UserSummary | null>(null);
  const [tenant, setTenant] = useState<TenantSummary | null>(null);
  const [isHydrating, setIsHydrating] = useState(true);

  const applySession = useCallback((auth: AuthResponse) => {
    setAccessToken(auth.accessToken);
    setTenantSlug(auth.tenant.slug);
    setUser(auth.user);
    setTenant(auth.tenant);
  }, []);

  const logout = useCallback(async () => {
    try {
      await api.post("/auth/logout");
    } finally {
      setAccessToken(null);
      setUser(null);
      setTenant(null);
    }
  }, []);

  // Attempt silent refresh from httpOnly cookie on initial load if no in-memory token exists
  useEffect(() => {
    let active = true;
    if (getAccessToken()) {
      setIsHydrating(false);
      return;
    }
    api
      .post<AuthResponse>("/auth/refresh", {})
      .then((res) => {
        if (active) {
          applySession(res.data);
        }
      })
      .catch(() => {
        // Not signed in — expected on public pages
      })
      .finally(() => {
        if (active) {
          setIsHydrating(false);
        }
      });
    return () => {
      active = false;
    };
  }, [applySession]);

  return (
    <AuthContext.Provider
      value={{
        user,
        tenant,
        isAuthenticated: Boolean(user && getAccessToken()),
        isHydrating,
        applySession,
        logout,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error("useAuth must be used inside AuthProvider");
  }
  return ctx;
}
