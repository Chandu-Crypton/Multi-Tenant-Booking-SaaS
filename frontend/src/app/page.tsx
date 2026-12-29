import Link from "next/link";

export default function HomePage() {
  return (
    <main className="mx-auto flex min-h-screen max-w-5xl flex-col justify-center px-6 py-16">
      <div className="max-w-2xl">
        <span className="inline-block rounded-full bg-brand-50 px-3 py-1 text-xs font-semibold text-brand-700">
          Multi-Tenant Booking SaaS
        </span>
        <h1 className="mt-4 text-4xl font-bold tracking-tight text-slate-900 sm:text-5xl">
          Scheduling built on strict, database-enforced tenant isolation.
        </h1>
        <p className="mt-4 text-lg text-slate-600">
          Launch an isolated booking workspace with subdomain routing, double-booking concurrency
          protection, Hibernate filters, and PostgreSQL Row-Level Security out of the box.
        </p>

        <div className="mt-8 flex flex-wrap gap-3">
          <Link
            href="/register"
            className="rounded-lg bg-brand-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-brand-700"
          >
            Create workspace
          </Link>
          <Link
            href="/login"
            className="rounded-lg border border-slate-300 bg-white px-5 py-2.5 text-sm font-semibold text-slate-800 hover:bg-slate-50"
          >
            Sign in
          </Link>
        </div>

        <div className="mt-10 rounded-xl border border-slate-200 bg-white p-5 text-sm text-slate-600">
          <p className="font-semibold text-slate-900">Try subdomain routing locally:</p>
          <p className="mt-1">
            After registering a workspace (for example <code className="rounded bg-slate-100 px-1.5 py-0.5 text-xs">acme</code>),
            share its public booking page at{" "}
            <code className="rounded bg-slate-100 px-1.5 py-0.5 text-xs">http://acme.localhost:3000/book</code>{" "}
            or <code className="rounded bg-slate-100 px-1.5 py-0.5 text-xs">http://localhost:3000/book?tenant=acme</code>.
          </p>
        </div>
      </div>
    </main>
  );
}
