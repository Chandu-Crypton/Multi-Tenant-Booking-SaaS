"use client";

import React, { useEffect } from "react";
import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { TenantNav } from "@/components/TenantNav";
import { EmptyState, ErrorState, LoadingState } from "@/components/StateViews";
import { api, extractApiError, setTenantSlug } from "@/lib/api";
import { useAuth } from "@/lib/auth-context";
import type { BookingItem, ResourceItem, StaffMember } from "@/lib/types";

export default function DashboardPage({ params }: { params: { tenantSlug: string } }) {
  const { tenantSlug } = params;
  const { isAuthenticated, isHydrating } = useAuth();

  useEffect(() => {
    setTenantSlug(tenantSlug);
  }, [tenantSlug]);

  const bookingsQuery = useQuery({
    queryKey: ["bookings", tenantSlug],
    enabled: isAuthenticated,
    queryFn: async () => (await api.get<BookingItem[]>("/bookings")).data,
  });

  const resourcesQuery = useQuery({
    queryKey: ["resources", tenantSlug],
    enabled: isAuthenticated,
    queryFn: async () => (await api.get<ResourceItem[]>("/resources")).data,
  });

  const staffQuery = useQuery({
    queryKey: ["staff", tenantSlug],
    enabled: isAuthenticated,
    queryFn: async () => (await api.get<StaffMember[]>("/staff")).data,
  });

  if (isHydrating) {
    return (
      <>
        <TenantNav tenantSlug={tenantSlug} />
        <main className="mx-auto max-w-6xl px-4 py-10 sm:px-6">
          <LoadingState label="Restoring session..." />
        </main>
      </>
    );
  }

  if (!isAuthenticated) {
    return (
      <>
        <TenantNav tenantSlug={tenantSlug} />
        <main className="mx-auto max-w-6xl px-4 py-10 sm:px-6">
          <EmptyState
            title="Sign in required"
            description="Sign in as an OWNER or MANAGER to view workspace metrics."
            action={
              <Link
                href="/login"
                className="inline-block rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white hover:bg-brand-700"
              >
                Go to Sign in
              </Link>
            }
          />
        </main>
      </>
    );
  }

  const loading = bookingsQuery.isLoading || resourcesQuery.isLoading || staffQuery.isLoading;
  const error = bookingsQuery.error || resourcesQuery.error || staffQuery.error;
  const bookings = bookingsQuery.data || [];
  const confirmedCount = bookings.filter((b) => b.status === "CONFIRMED").length;
  const cancelledCount = bookings.filter((b) => b.status === "CANCELLED").length;

  return (
    <>
      <TenantNav tenantSlug={tenantSlug} />
      <main className="mx-auto max-w-6xl space-y-6 px-4 py-8 sm:px-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-slate-900">Workspace Dashboard</h1>
            <p className="text-sm text-slate-500">Overview for {tenantSlug}</p>
          </div>
          <Link
            href={`/t/${tenantSlug}/book`}
            className="rounded-lg border border-slate-300 bg-white px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50"
          >
            Open public booking page
          </Link>
        </div>

        {loading ? (
          <LoadingState label="Loading workspace overview..." />
        ) : error ? (
          <ErrorState
            message={extractApiError(error).message}
            onRetry={() => {
              bookingsQuery.refetch();
              resourcesQuery.refetch();
              staffQuery.refetch();
            }}
          />
        ) : (
          <>
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <div className="rounded-xl border border-slate-200 bg-white p-5">
                <p className="text-xs font-medium uppercase text-slate-500">Confirmed Bookings</p>
                <p className="mt-2 text-3xl font-bold text-slate-900">{confirmedCount}</p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-white p-5">
                <p className="text-xs font-medium uppercase text-slate-500">Cancelled</p>
                <p className="mt-2 text-3xl font-bold text-slate-900">{cancelledCount}</p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-white p-5">
                <p className="text-xs font-medium uppercase text-slate-500">Resources</p>
                <p className="mt-2 text-3xl font-bold text-slate-900">{resourcesQuery.data?.length || 0}</p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-white p-5">
                <p className="text-xs font-medium uppercase text-slate-500">Staff Members</p>
                <p className="mt-2 text-3xl font-bold text-slate-900">{staffQuery.data?.length || 0}</p>
              </div>
            </div>

            <div className="rounded-xl border border-slate-200 bg-white p-6">
              <div className="flex items-center justify-between">
                <h2 className="text-base font-semibold text-slate-900">Recent Bookings</h2>
                <Link href={`/t/${tenantSlug}/bookings`} className="text-xs font-semibold text-brand-600 hover:underline">
                  View all
                </Link>
              </div>
              {bookings.length === 0 ? (
                <div className="mt-4">
                  <EmptyState
                    title="No bookings yet"
                    description="Share your public booking link or create a booking manually."
                  />
                </div>
              ) : (
                <div className="mt-4 overflow-x-auto">
                  <table className="w-full text-left text-sm">
                    <thead className="border-b border-slate-200 text-xs uppercase text-slate-500">
                      <tr>
                        <th className="py-2 pr-4">Start (UTC)</th>
                        <th className="py-2 pr-4">End (UTC)</th>
                        <th className="py-2 pr-4">Resource</th>
                        <th className="py-2">Status</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {bookings.slice(0, 5).map((b) => (
                        <tr key={b.id}>
                          <td className="py-2.5 pr-4">{new Date(b.startAt).toLocaleString()}</td>
                          <td className="py-2.5 pr-4">{new Date(b.endAt).toLocaleString()}</td>
                          <td className="py-2.5 pr-4 font-mono text-xs text-slate-500">{b.resourceId.slice(0, 8)}</td>
                          <td className="py-2.5">
                            <span className="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs font-medium text-slate-700">
                              {b.status}
                            </span>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          </>
        )}
      </main>
    </>
  );
}
