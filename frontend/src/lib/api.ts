import axios, { AxiosError, InternalAxiosRequestConfig } from "axios";
import type { ApiErrorResponse, AuthResponse } from "./types";

/**
 * In-memory access token storage — never persisted to localStorage or sessionStorage.
 * Refresh tokens live exclusively in an httpOnly cookie managed by the backend.
 */
let accessTokenInMemory: string | null = null;
let currentTenantSlug: string | null = null;
let refreshPromise: Promise<string | null> | null = null;

export function setAccessToken(token: string | null) {
  accessTokenInMemory = token;
}

export function getAccessToken(): string | null {
  return accessTokenInMemory;
}

export function setTenantSlug(slug: string | null) {
  currentTenantSlug = slug ? slug.trim().toLowerCase() : null;
}

export function getTenantSlug(): string | null {
  return currentTenantSlug;
}

export const api = axios.create({
  baseURL: process.env.NEXT_PUBLIC_API_URL || "/api/v1",
  withCredentials: true,
  headers: {
    "Content-Type": "application/json",
  },
});

api.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  if (accessTokenInMemory) {
    config.headers.Authorization = `Bearer ${accessTokenInMemory}`;
  }
  if (currentTenantSlug && !config.headers["X-Tenant-Slug"]) {
    config.headers["X-Tenant-Slug"] = currentTenantSlug;
  }
  return config;
});

async function refreshAccessToken(): Promise<string | null> {
  if (!refreshPromise) {
    refreshPromise = axios
      .post<AuthResponse>(
        `${process.env.NEXT_PUBLIC_API_URL || "/api/v1"}/auth/refresh`,
        {},
        { withCredentials: true }
      )
      .then((res) => {
        accessTokenInMemory = res.data.accessToken;
        currentTenantSlug = res.data.tenant.slug;
        return res.data.accessToken;
      })
      .catch(() => {
        accessTokenInMemory = null;
        return null;
      })
      .finally(() => {
        refreshPromise = null;
      });
  }
  return refreshPromise;
}

api.interceptors.response.use(
  (response) => response,
  async (error: AxiosError<ApiErrorResponse>) => {
    const original = error.config as (InternalAxiosRequestConfig & { _retry?: boolean }) | undefined;
    if (
      error.response?.status === 401 &&
      original &&
      !original._retry &&
      !original.url?.includes("/auth/login") &&
      !original.url?.includes("/auth/refresh") &&
      !original.url?.includes("/auth/register-tenant") &&
      !original.url?.includes("/public/")
    ) {
      original._retry = true;
      const newToken = await refreshAccessToken();
      if (newToken) {
        original.headers.Authorization = `Bearer ${newToken}`;
        return api(original);
      }
    }
    return Promise.reject(error);
  }
);

export function extractApiError(err: unknown): { status?: number; code: string; message: string } {
  if (axios.isAxiosError<ApiErrorResponse>(err)) {
    const data = err.response?.data;
    const detailEntries = data?.details ? Object.entries(data.details) : [];
    const detailText =
      detailEntries.length > 0
        ? detailEntries.map(([field, msg]) => `${field}: ${String(msg)}`).join(", ")
        : null;
    const baseMessage = data?.message || err.message || "Something went wrong. Please try again.";
    return {
      status: err.response?.status,
      code: data?.code || "REQUEST_FAILED",
      message: detailText && data?.code === "VALIDATION_ERROR" ? `${baseMessage} (${detailText})` : baseMessage,
    };
  }
  if (err instanceof Error) {
    return { code: "ERROR", message: err.message };
  }
  return { code: "UNKNOWN_ERROR", message: "An unexpected error occurred." };
}
