"use client";

import React, { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { TenantNav } from "@/components/TenantNav";
import { EmptyState, ErrorState, LoadingState } from "@/components/StateViews";
import { api, extractApiError, setTenantSlug } from "@/lib/api";
import type { BookingItem, ResourceItem } from "@/lib/types";

export default function BookingsPage({ params }: { params: { tenantSlug: string } }) {
  const { tenantSlug } = params;
  const queryClient = useQueryClient();

  const [resourceId, setResourceId] = useState("");
  const [startAt, setStartAt] = useState("");
  const [endAt, setEndAt] = useState("");
  const [notes, setNotes] = useState("");
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  useEffect(() => {
    setTenantSlug(tenantSlug);
  }, [tenantSlug]);

  const resourcesQuery = useQuery({
    queryKey: ["resources", tenantSlug],
    queryFn: async () => (await api.get<ResourceItem[]>("/resources")).data,
  });

  const bookingsQuery = useQuery({
    queryKey: ["bookings", tenantSlug],
    queryFn: async () => (await api.get<BookingItem[]>("/bookings")).data,
  });

  const activeResourceId = resourceId || resourcesQuery.data?.[0]?.id || "";

  const createMutation = useMutation({
    mutationFn: async () =>
      (
        await api.post<BookingItem>("/bookings", {
          resourceId: activeResourceId,
          startAt: new Date(startAt).toISOString(),
          endAt: new Date(endAt).toISOString(),
          notes: notes.trim() || undefined,
        })
      ).data,
    onMutate: () => {
      setActionError(null);
      setActionSuccess(null);
    },
    onSuccess: () => {
      setActionSuccess("Booking created successfully.");
      setNotes("");
      queryClient.invalidateQueries({ queryKey: ["bookings", tenantSlug] });
    },
    onError: (err) => {
      const parsed = extractApiError(err);
      setActionError(
        parsed.status === 409 ? `Conflict (409): ${parsed.message}` : parsed.message
      );
    },
  });

  const cancelMutation = useMutation({
    mutationFn: async (id: string) => (await api.patch<BookingItem>(`/bookings/${id}/cancel`)).data,
    onSuccess: () => {
      setActionSuccess("Booking cancelled.");
      queryClient.invalidateQueries({ queryKey: ["bookings", tenantSlug] });
    },
    onError: (err) => setActionError(extractApiError(err).message),
  });

  return (
    <>
      <TenantNav tenantSlug={tenantSlug} />
      <main className="mx-auto max-w-6xl space-y-6 px-4 py-8 sm:px-6">
        <h1 className="text-2xl font-bold text-slate-900">Bookings</h1>

        {actionError && (
          <div role="alert" className="rounded-xl border border-amber-300 bg-amber-50 p-4 text-sm text-amber-900">
            {actionError}
          </div>
        )}

        {actionSuccess && (
          <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 p-4 text-sm text-emerald-800">
            {actionSuccess}
          </div>
        )}

        <form
          onSubmit={(e) => {
            e.preventDefault();
            createMutation.mutate();
          }}
          className="grid gap-3 rounded-xl border border-slate-200 bg-white p-5 sm:grid-cols-2 lg:grid-cols-5"
        >
          <select
            required
            value={activeResourceId}
            onChange={(e) => setResourceId(e.target.value)}
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          >
            <option value="">Select resource</option>
            {(resourcesQuery.data || []).map((r) => (
              <option key={r.id} value={r.id}>
                {r.name}
              </option>
            ))}
          </select>
          <input
            required
            type="datetime-local"
            value={startAt}
            onChange={(e) => setStartAt(e.target.value)}
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
          <input
            required
            type="datetime-local"
            value={endAt}
            onChange={(e) => setEndAt(e.target.value)}
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
          <input
            placeholder="Notes (optional)"
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
          <button
            type="submit"
            disabled={!activeResourceId || createMutation.isPending}
            className="rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white hover:bg-brand-700 disabled:bg-slate-300"
          >
            {createMutation.isPending ? "Booking..." : "Create Booking"}
          </button>
        </form>

        {bookingsQuery.isLoading ? (
          <LoadingState label="Loading bookings..." />
        ) : bookingsQuery.isError ? (
          <ErrorState
            message={extractApiError(bookingsQuery.error).message}
            onRetry={() => bookingsQuery.refetch()}
          />
        ) : (bookingsQuery.data || []).length === 0 ? (
          <EmptyState title="No bookings found" description="Create a booking above to get started." />
        ) : (
          <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-500">
                <tr>
                  <th className="px-4 py-3">Start</th>
                  <th className="px-4 py-3">End</th>
                  <th className="px-4 py-3">Resource</th>
                  <th className="px-4 py-3">Status</th>
                  <th className="px-4 py-3">Version</th>
                  <th className="px-4 py-3 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {(bookingsQuery.data || []).map((b) => (
                  <tr key={b.id}>
                    <td className="px-4 py-3">{new Date(b.startAt).toLocaleString()}</td>
                    <td className="px-4 py-3">{new Date(b.endAt).toLocaleString()}</td>
                    <td className="px-4 py-3 font-mono text-xs text-slate-500">{b.resourceId.slice(0, 8)}</td>
                    <td className="px-4 py-3">
                      <span className="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs font-medium text-slate-700">
                        {b.status}
                      </span>
                    </td>
                    <td className="px-4 py-3 text-xs text-slate-500">v{b.version}</td>
                    <td className="px-4 py-3 text-right">
                      {b.status !== "CANCELLED" && b.status !== "COMPLETED" && (
                        <button
                          type="button"
                          onClick={() => cancelMutation.mutate(b.id)}
                          className="rounded-lg border border-rose-200 px-3 py-1 text-xs font-medium text-rose-700 hover:bg-rose-50"
                        >
                          Cancel
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </main>
    </>
  );
}
