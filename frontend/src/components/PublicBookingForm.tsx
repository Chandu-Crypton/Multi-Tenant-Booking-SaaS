"use client";

import React, { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, extractApiError } from "@/lib/api";
import type { BookingItem, ResourceItem, TimeSlot } from "@/lib/types";
import { EmptyState, ErrorState, LoadingState } from "./StateViews";

function todayIsoDate(): string {
  const now = new Date();
  const y = now.getUTCFullYear();
  const m = String(now.getUTCMonth() + 1).padStart(2, "0");
  const d = String(now.getUTCDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

export function PublicBookingForm({ tenantSlug }: { tenantSlug: string }) {
  const queryClient = useQueryClient();
  const [selectedResourceId, setSelectedResourceId] = useState<string>("");
  const [selectedDate, setSelectedDate] = useState<string>(todayIsoDate());
  const [selectedSlot, setSelectedSlot] = useState<TimeSlot | null>(null);
  const [clientName, setClientName] = useState("");
  const [clientEmail, setClientEmail] = useState("");
  const [notes, setNotes] = useState("");
  const [confirmedBooking, setConfirmedBooking] = useState<BookingItem | null>(null);
  const [conflictMessage, setConflictMessage] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const resourcesQuery = useQuery({
    queryKey: ["public-resources", tenantSlug],
    queryFn: async () => {
      const res = await api.get<ResourceItem[]>(`/public/${tenantSlug}/resources`, {
        headers: { "X-Tenant-Slug": tenantSlug },
      });
      return res.data;
    },
  });

  const activeResourceId = selectedResourceId || resourcesQuery.data?.[0]?.id || "";

  const availabilityQuery = useQuery({
    queryKey: ["public-availability", tenantSlug, activeResourceId, selectedDate],
    enabled: Boolean(activeResourceId && selectedDate),
    queryFn: async () => {
      const res = await api.get<TimeSlot[]>(`/public/${tenantSlug}/availability`, {
        params: { resourceId: activeResourceId, date: selectedDate },
        headers: { "X-Tenant-Slug": tenantSlug },
      });
      return res.data;
    },
  });

  const bookMutation = useMutation({
    mutationFn: async () => {
      if (!selectedSlot) {
        throw new Error("Please select an available time slot.");
      }
      const res = await api.post<BookingItem>(
        `/public/${tenantSlug}/bookings`,
        {
          resourceId: activeResourceId,
          clientName: clientName.trim(),
          clientEmail: clientEmail.trim(),
          startAt: selectedSlot.startAt,
          endAt: selectedSlot.endAt,
          notes: notes.trim() || undefined,
        },
        { headers: { "X-Tenant-Slug": tenantSlug } }
      );
      return res.data;
    },
    onMutate: () => {
      setConflictMessage(null);
      setErrorMessage(null);
      setConfirmedBooking(null);
    },
    onSuccess: (booking) => {
      setConfirmedBooking(booking);
      setSelectedSlot(null);
      setNotes("");
      queryClient.invalidateQueries({
        queryKey: ["public-availability", tenantSlug, activeResourceId, selectedDate],
      });
    },
    onError: (err) => {
      const parsed = extractApiError(err);
      if (parsed.status === 409 || parsed.code === "BOOKING_CONFLICT") {
        setConflictMessage(
          parsed.message || "This slot was just booked by someone else. Please pick another time."
        );
        queryClient.invalidateQueries({
          queryKey: ["public-availability", tenantSlug, activeResourceId, selectedDate],
        });
      } else {
        setErrorMessage(parsed.message);
      }
    },
  });

  if (resourcesQuery.isLoading) {
    return <LoadingState label={`Loading ${tenantSlug} resources...`} />;
  }

  if (resourcesQuery.isError) {
    return (
      <ErrorState
        title="Could not load booking page"
        message={extractApiError(resourcesQuery.error).message}
        onRetry={() => resourcesQuery.refetch()}
      />
    );
  }

  const resources = resourcesQuery.data || [];
  if (resources.length === 0) {
    return (
      <EmptyState
        title="No bookable resources yet"
        description={`${tenantSlug} hasn't published any active resources. Check back soon.`}
      />
    );
  }

  return (
    <div className="space-y-6">
      {conflictMessage && (
        <div
          role="alert"
          data-testid="booking-conflict-banner"
          className="rounded-xl border border-amber-300 bg-amber-50 p-4 text-sm text-amber-900"
        >
          <p className="font-semibold">Slot no longer available (Conflict 409)</p>
          <p className="mt-1">{conflictMessage}</p>
        </div>
      )}

      {errorMessage && (
        <div role="alert" className="rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-800">
          <p className="font-semibold">Booking failed</p>
          <p className="mt-1">{errorMessage}</p>
        </div>
      )}

      {confirmedBooking && (
        <div
          role="status"
          data-testid="booking-confirmed-banner"
          className="rounded-xl border border-emerald-200 bg-emerald-50 p-4 text-sm text-emerald-900"
        >
          <p className="font-semibold">Booking confirmed!</p>
          <p className="mt-1">
            Reference <span className="font-mono text-xs">{confirmedBooking.id}</span> —{" "}
            {new Date(confirmedBooking.startAt).toLocaleString()} to{" "}
            {new Date(confirmedBooking.endAt).toLocaleTimeString()}
          </p>
        </div>
      )}

      <div className="grid gap-6 md:grid-cols-2">
        <div className="space-y-4 rounded-xl border border-slate-200 bg-white p-6">
          <h2 className="text-base font-semibold text-slate-900">1. Choose resource &amp; date</h2>
          <div>
            <label htmlFor="resource" className="block text-xs font-medium text-slate-700">
              Resource
            </label>
            <select
              id="resource"
              value={activeResourceId}
              onChange={(e) => {
                setSelectedResourceId(e.target.value);
                setSelectedSlot(null);
              }}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
            >
              {resources.map((r) => (
                <option key={r.id} value={r.id}>
                  {r.name} ({r.type} · cap {r.capacity})
                </option>
              ))}
            </select>
          </div>

          <div>
            <label htmlFor="date" className="block text-xs font-medium text-slate-700">
              Date (UTC)
            </label>
            <input
              id="date"
              type="date"
              value={selectedDate}
              onChange={(e) => {
                setSelectedDate(e.target.value);
                setSelectedSlot(null);
              }}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
            />
          </div>

          <div>
            <p className="mb-2 text-xs font-medium text-slate-700">Available slots</p>
            {availabilityQuery.isLoading ? (
              <LoadingState label="Checking availability..." />
            ) : availabilityQuery.isError ? (
              <ErrorState
                message={extractApiError(availabilityQuery.error).message}
                onRetry={() => availabilityQuery.refetch()}
              />
            ) : (availabilityQuery.data || []).length === 0 ? (
              <EmptyState title="No slots" description="No availability rules match this date." />
            ) : (
              <div className="grid grid-cols-2 gap-2">
                {(availabilityQuery.data || []).map((slot) => {
                  const isSelected = selectedSlot?.startAt === slot.startAt;
                  const label = new Date(slot.startAt).toISOString().slice(11, 16) + " UTC";
                  return (
                    <button
                      key={slot.startAt}
                      type="button"
                      disabled={!slot.available}
                      onClick={() => setSelectedSlot(slot)}
                      className={`rounded-lg border px-3 py-2 text-xs font-medium transition ${
                        !slot.available
                          ? "cursor-not-allowed border-slate-100 bg-slate-100 text-slate-400 line-through"
                          : isSelected
                          ? "border-brand-600 bg-brand-600 text-white"
                          : "border-slate-200 bg-white text-slate-800 hover:border-brand-500"
                      }`}
                    >
                      {label}
                    </button>
                  );
                })}
              </div>
            )}
          </div>
        </div>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            bookMutation.mutate();
          }}
          className="space-y-4 rounded-xl border border-slate-200 bg-white p-6"
        >
          <h2 className="text-base font-semibold text-slate-900">2. Your details</h2>

          <div>
            <label htmlFor="clientName" className="block text-xs font-medium text-slate-700">
              Full name
            </label>
            <input
              id="clientName"
              required
              value={clientName}
              onChange={(e) => setClientName(e.target.value)}
              placeholder="Jane Doe"
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
            />
          </div>

          <div>
            <label htmlFor="clientEmail" className="block text-xs font-medium text-slate-700">
              Email address
            </label>
            <input
              id="clientEmail"
              type="email"
              required
              value={clientEmail}
              onChange={(e) => setClientEmail(e.target.value)}
              placeholder="jane@example.com"
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
            />
          </div>

          <div>
            <label htmlFor="notes" className="block text-xs font-medium text-slate-700">
              Notes (optional)
            </label>
            <textarea
              id="notes"
              rows={3}
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              placeholder="Any special requests..."
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
            />
          </div>

          <button
            type="submit"
            disabled={!selectedSlot || bookMutation.isPending}
            className="w-full rounded-lg bg-brand-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-brand-700 disabled:cursor-not-allowed disabled:bg-slate-300"
          >
            {bookMutation.isPending ? "Confirming..." : "Confirm Booking"}
          </button>
        </form>
      </div>
    </div>
  );
}
