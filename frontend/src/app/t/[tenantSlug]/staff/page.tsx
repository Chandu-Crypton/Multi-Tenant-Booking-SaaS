"use client";

import React, { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { TenantNav } from "@/components/TenantNav";
import { EmptyState, ErrorState, LoadingState } from "@/components/StateViews";
import { api, extractApiError, setTenantSlug } from "@/lib/api";
import type { StaffMember, UserRole } from "@/lib/types";

export default function StaffPage({ params }: { params: { tenantSlug: string } }) {
  const { tenantSlug } = params;
  const queryClient = useQueryClient();

  const [displayName, setDisplayName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [role, setRole] = useState<UserRole>("STAFF");
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    setTenantSlug(tenantSlug);
  }, [tenantSlug]);

  const staffQuery = useQuery({
    queryKey: ["staff", tenantSlug],
    queryFn: async () => (await api.get<StaffMember[]>("/staff")).data,
  });

  const createMutation = useMutation({
    mutationFn: async () => {
      const res = await api.post<StaffMember>("/staff", {
        displayName: displayName.trim(),
        email: email.trim(),
        password,
        role,
        workingHours: { monFri: "09:00-17:00" },
      });
      return res.data;
    },
    onMutate: () => setFormError(null),
    onSuccess: () => {
      setDisplayName("");
      setEmail("");
      setPassword("");
      queryClient.invalidateQueries({ queryKey: ["staff", tenantSlug] });
    },
    onError: (err) => setFormError(extractApiError(err).message),
  });

  const toggleActiveMutation = useMutation({
    mutationFn: async ({ id, active }: { id: string; active: boolean }) =>
      (await api.patch<StaffMember>(`/staff/${id}`, { active })).data,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["staff", tenantSlug] }),
  });

  return (
    <>
      <TenantNav tenantSlug={tenantSlug} />
      <main className="mx-auto max-w-6xl space-y-6 px-4 py-8 sm:px-6">
        <h1 className="text-2xl font-bold text-slate-900">Staff</h1>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            createMutation.mutate();
          }}
          className="grid gap-3 rounded-xl border border-slate-200 bg-white p-5 sm:grid-cols-2 lg:grid-cols-5"
        >
          <input
            required
            placeholder="Display name"
            value={displayName}
            onChange={(e) => setDisplayName(e.target.value)}
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
          <input
            required
            type="email"
            placeholder="Email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
          <input
            required
            minLength={8}
            type="password"
            placeholder="Temp password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
          <select
            value={role}
            onChange={(e) => setRole(e.target.value as UserRole)}
            className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
          >
            <option value="STAFF">STAFF</option>
            <option value="MANAGER">MANAGER</option>
          </select>
          <button
            type="submit"
            disabled={createMutation.isPending}
            className="rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white hover:bg-brand-700 disabled:bg-slate-300"
          >
            {createMutation.isPending ? "Adding..." : "Add Staff"}
          </button>
          {formError && (
            <div role="alert" className="sm:col-span-2 lg:col-span-5 text-sm text-rose-700">
              {formError}
            </div>
          )}
        </form>

        {staffQuery.isLoading ? (
          <LoadingState label="Loading staff..." />
        ) : staffQuery.isError ? (
          <ErrorState message={extractApiError(staffQuery.error).message} onRetry={() => staffQuery.refetch()} />
        ) : (staffQuery.data || []).length === 0 ? (
          <EmptyState title="No staff members" description="Add your first team member above." />
        ) : (
          <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-500">
                <tr>
                  <th className="px-4 py-3">Name</th>
                  <th className="px-4 py-3">Status</th>
                  <th className="px-4 py-3">Working Hours</th>
                  <th className="px-4 py-3 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {(staffQuery.data || []).map((member) => (
                  <tr key={member.id}>
                    <td className="px-4 py-3 font-medium text-slate-900">{member.displayName}</td>
                    <td className="px-4 py-3">
                      <span
                        className={`rounded-full px-2.5 py-0.5 text-xs font-medium ${
                          member.active ? "bg-emerald-50 text-emerald-700" : "bg-slate-100 text-slate-500"
                        }`}
                      >
                        {member.active ? "Active" : "Inactive"}
                      </span>
                    </td>
                    <td className="px-4 py-3 font-mono text-xs text-slate-500">
                      {JSON.stringify(member.workingHours)}
                    </td>
                    <td className="px-4 py-3 text-right">
                      <button
                        type="button"
                        onClick={() => toggleActiveMutation.mutate({ id: member.id, active: !member.active })}
                        className="rounded-lg border border-slate-200 px-3 py-1 text-xs font-medium text-slate-700 hover:bg-slate-50"
                      >
                        {member.active ? "Deactivate" : "Activate"}
                      </button>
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
