import { PublicBookingForm } from "@/components/PublicBookingForm";

export default function PublicBookingPage({ params }: { params: { tenantSlug: string } }) {
  const { tenantSlug } = params;

  return (
    <main className="mx-auto min-h-screen max-w-4xl px-4 py-12 sm:px-6">
      <div className="mb-8">
        <span className="inline-block rounded-full bg-brand-50 px-3 py-1 text-xs font-semibold uppercase tracking-wide text-brand-700">
          Public Booking
        </span>
        <h1 className="mt-3 text-3xl font-bold text-slate-900">Book with {tenantSlug}</h1>
        <p className="mt-1 text-sm text-slate-600">
          Select an available time slot below — no account required.
        </p>
      </div>

      <PublicBookingForm tenantSlug={tenantSlug} />
    </main>
  );
}
