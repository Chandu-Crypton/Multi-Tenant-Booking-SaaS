"use client";

import React, { useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { api, extractApiError } from "@/lib/api";
import { useAuth } from "@/lib/auth-context";
import type { AuthResponse, TenantPlan } from "@/lib/types";

export default function RegisterPage() {
  const router = useRouter();
  const { applySession } = useAuth();
  const [tenantName, setTenantName] = useState("");
  const [tenantSlug, setTenantSlug] = useState("");
  const [plan, setPlan] = useState<TenantPlan>("FREE");
  const [ownerName, setOwnerName] = useState("");
  const [ownerEmail, setOwnerEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      const res = await api.post<AuthResponse>("/auth/register-tenant", {
        tenantName: tenantName.trim(),
        tenantSlug: tenantSlug.trim().toLowerCase(),
        plan,
        ownerName: ownerName.trim(),
        ownerEmail: ownerEmail.trim(),
        password,
      });
      applySession(res.data);
      router.push(`/t/${res.data.tenant.slug}/dashboard`);
    } catch (err) {
      setError(extractApiError(err).message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className="mx-auto flex min-h-screen max-w-md flex-col justify-center px-6 py-12">
      <div className="rounded-2xl border border-slate-200 bg-white p-8 shadow-sm">
        <h1 className="text-2xl font-bold text-slate-900">Create your workspace</h1>
        <p className="mt-1 text-sm text-slate-500">Provision an isolated tenant and owner account.</p>

        {error && (
          <div role="alert" className="mt-4 rounded-lg border border-rose-200 bg-rose-50 p-3 text-sm text-rose-800">
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit} className="mt-6 space-y-4">
          <div>
            <label htmlFor="tenantName" className="block text-xs font-medium text-slate-700">
              Organization name
            </label>
            <input
              id="tenantName"
              required
              value={tenantName}
              onChange={(e) => {
                setTenantName(e.target.value);
                if (!tenantSlug) {
                  setTenantSlug(
                    e.target.value
                      .toLowerCase()
                      .replace(/[^a-z0-9]+/g, "-")
                      .replace(/^-|-$/g, "")
                  );
                }
              }}
              placeholder="Acme Studios"
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
            />
          </div>

          <div>
            <label htmlFor="tenantSlug" className="block text-xs font-medium text-slate-700">
              Subdomain slug
            </label>
            <div className="mt-1 flex rounded-lg border border-slate-300 focus-within:border-brand-500">
              <input
                id="tenantSlug"
                required
                pattern="[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"
                value={tenantSlug}
                onChange={(e) => setTenantSlug(e.target.value.toLowerCase())}
                placeholder="acme"
                className="w-full rounded-l-lg px-3 py-2 text-sm focus:outline-none"
              />
              <span className="inline-flex items-center rounded-r-lg border-l border-slate-200 bg-slate-50 px-3 text-xs text-slate-500">
                .localhost
              </span>
            </div>
          </div>

          <div>
            <label htmlFor="plan" className="block text-xs font-medium text-slate-700">
              Plan
            </label>
            <select
              id="plan"
              value={plan}
              onChange={(e) => setPlan(e.target.value as TenantPlan)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
            >
              <option value="FREE">Free</option>
              <option value="PRO">Pro</option>
              <option value="ENTERPRISE">Enterprise</option>
            </select>
          </div>

          <div>
            <label htmlFor="ownerName" className="block text-xs font-medium text-slate-700">
              Owner full name
            </label>
            <input
              id="ownerName"
              required
              value={ownerName}
              onChange={(e) => setOwnerName(e.target.value)}
              placeholder="Alex Rivera"
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
            />
          </div>

          <div>
            <label htmlFor="ownerEmail" className="block text-xs font-medium text-slate-700">
              Owner email
            </label>
            <input
              id="ownerEmail"
              type="email"
              required
              value={ownerEmail}
              onChange={(e) => setOwnerEmail(e.target.value)}
              placeholder="alex@acme.io"
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
            />
          </div>

          <div>
            <label htmlFor="password" className="block text-xs font-medium text-slate-700">
              Password (min 8 chars)
            </label>
            <input
              id="password"
              type="password"
              required
              minLength={8}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
            />
          </div>

          <button
            type="submit"
            disabled={submitting}
            className="w-full rounded-lg bg-brand-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-brand-700 disabled:bg-slate-300"
          >
            {submitting ? "Creating workspace..." : "Create workspace"}
          </button>
        </form>

        <p className="mt-6 text-center text-sm text-slate-600">
          Already registered?{" "}
          <Link href="/login" className="font-semibold text-brand-600 hover:text-brand-700">
            Sign in
          </Link>
        </p>
      </div>
    </main>
  );
}
