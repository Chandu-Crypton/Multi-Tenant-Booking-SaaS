"use client";

import React, { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { TenantNav } from "@/components/TenantNav";
import { EmptyState, ErrorState, LoadingState } from "@/components/StateViews";
import { api, extractApiError, setTenantSlug } from "@/lib/api";
import type { ResourceItem, ResourceType } from "@/lib/types";

export default function ResourcesPage({ params }: { params: { tenantSlug: string } }) {
  const { tenantSlug } = params;
  const queryClient = useQueryClient();

  const [name, setName] = useState("");
  const [type, setType] = useState<ResourceType>("ROOM");
  const [capacity, setCapacity] = useState(4);
  const [description, setDescription] = useState("");
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    setTenantSlug(tenantSlug);
  }, [tenantSlug]);

  const resourcesQuery = useQuery({
    queryKey: ["resources", tenantSlug],
    queryFn: async () => (await api.get<ResourceItem[]>("/resources")).data,
  });

  const createMutation = useMutation({
    mutationFn: async () =>
      (
        await api.post<ResourceItem>("/resources", {
          name: name.trim(),
          type,
          capacity,
          description: description.trim() || undefined,
          staffIds: [],
        })
      ).data,
    onMutate: () => setFormError(null),
    onSuccess: () => {
      setName("");
      setDescription("");
      setCapacity(4);
      queryClient.invalidateQueries({ queryKey: ["resources", tenantSlug] });
    },
    onError: (err) => setFormError(extractApiError(err).message),
  });

  const toggleActiveMutation = useMutation({
    mutationFn: async ({ id, active }: { id: string; active: boolean }) =>
      (await api.patch<ResourceItem>(`/resources/${id}`, { active })).data,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["resources", tenantSlug] }),
  });

  return (
    <>
      <TenantNav tenantSlug={tenantSlug} />
      <main className="mx-auto max-w-6xl space-y-6 px-4 py-8 sm:px-6">
        <h1 className="text-2xl font-bold text-slate-900">Resources</h1>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            createMutation.mutate();
          }}
          className="grid gap-3 rounded-xl border border-slate-200 bg-white p-5 sm:grid-cols-2 lg:grid-cols-5"
        >
          <input
            required
            placeholder="Resource name"
            value={name}
            onChange={(e) => setName(e.target.value)}
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
          <select
            value={type}
            onChange={(e) => setType(e.target.value as ResourceType)}
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          >
            <option value="ROOM">ROOM</option>
            <option value="DESK">DESK</option>
            <option value="MACHINE">MACHINE</option>
            <option value="CHAIR">CHAIR</option>
          </select>
          <input
            required
            type="number"
            min={1}
            max={500}
            value={capacity}
            onChange={(e) => setCapacity(Number(e.target.value))}
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
          <input
            placeholder="Description (optional)"
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
          <button
            type="submit"
            disabled={createMutation.isPending}
            className="rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white hover:bg-brand-700 disabled:bg-slate-300"
          >
            {createMutation.isPending ? "Creating..." : "Add Resource"}
          </button>
          {formError && (
            <div role="alert" className="sm:col-span-2 lg:col-span-5 text-sm text-rose-700">
              {formError}
            </div>
          )}
        </form>

        {resourcesQuery.isLoading ? (
          <LoadingState label="Loading resources..." />
        ) : resourcesQuery.isError ? (
          <ErrorState
            message={extractApiError(resourcesQuery.error).message}
            onRetry={() => resourcesQuery.refetch()}
          />
        ) : (resourcesQuery.data || []).length === 0 ? (
          <EmptyState
            title="No resources configured"
            description="Create a room, desk, machine, or chair to start accepting bookings."
          />
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {(resourcesQuery.data || []).map((r) => (
              <div key={r.id} className="rounded-xl border border-slate-200 bg-white p-5">
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <h2 className="font-semibold text-slate-900">{r.name}</h2>
                    <p className="text-xs text-slate-500">
                      {r.type} · Capacity {r.capacity}
                    </p>
                  </div>
                  <span
                    className={`rounded-full px-2.5 py-0.5 text-xs font-medium ${
                      r.active ? "bg-emerald-50 text-emerald-700" : "bg-slate-100 text-slate-500"
                    }`}
                  >
                    {r.active ? "Active" : "Paused"}
                  </span>
                </div>
                {r.description && <p className="mt-2 text-sm text-slate-600">{r.description}</p>}
                <button
                  type="button"
                  onClick={() => toggleActiveMutation.mutate({ id: r.id, active: !r.active })}
                  className="mt-4 rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
                >
                  {r.active ? "Pause bookings" : "Resume bookings"}
                </button>
              </div>
            ))}
          </div>
        )}
      </main>
    </>
  );
}
