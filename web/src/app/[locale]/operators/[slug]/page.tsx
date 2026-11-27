import { getTranslations, setRequestLocale } from 'next-intl/server';
import { notFound } from 'next/navigation';
import { TourCard } from '@/components/TourCard';
import { ContactButtons } from '@/components/ui';
import { api } from '@/lib/api';
import { httpHref, shortDate } from '@/lib/format';

export const dynamic = 'force-dynamic';

export async function generateMetadata({ params }: { params: Promise<{ locale: string; slug: string }> }) {
  const { locale, slug } = await params;
  setRequestLocale(locale);
  const operator = (await api.operators()).find((o) => o.slug === slug);
  return operator ? { title: operator.name } : {};
}

export default async function OperatorPage({ params }: { params: Promise<{ locale: string; slug: string }> }) {
  const { locale, slug } = await params;
  setRequestLocale(locale);
  const operator = (await api.operators()).find((o) => o.slug === slug);
  if (!operator) notFound();
  const [t, result] = await Promise.all([getTranslations('operator'), api.search({ operator: slug, sort: 'DEPARTURE' })]);
  const initials = operator.name.split(' ').map((w) => w[0]).slice(0, 2).join('');
  return (
    <div className="wrap flex flex-col gap-10 pt-8">
      <header className="grid gap-6 lg:grid-cols-[1fr_360px]">
        <div className="flex items-start gap-4">
          <span className="flex h-16 w-16 shrink-0 items-center justify-center rounded-full bg-brand-tint font-display text-xl font-extrabold text-brand" aria-hidden="true">{initials}</span>
          <div className="flex flex-col gap-2">
            <h1 className="font-display text-[32px] font-extrabold leading-tight md:text-[52px]">{operator.name}</h1>
            <p className="text-ink-secondary">{t('summary', { count: operator.tourCount })}</p>
            {operator.lastCheckedAt && <p className="text-sm text-ink-muted">{t('checked', { date: shortDate(operator.lastCheckedAt, locale) })}</p>}
          </div>
        </div>
        <div className="ts-card ts-raised p-5"><ContactButtons operator={operator.name} contacts={operator.contacts} /></div>
      </header>
      <section className="flex flex-col gap-3">
        <h2 className="font-display text-[22px] font-extrabold md:text-3xl">{t('tours')}</h2>
        {result.items.map((tour) => <TourCard key={tour.slug} tour={tour} />)}
      </section>
      <section className="flex flex-col gap-3">
        <h2 className="font-display text-[22px] font-extrabold md:text-3xl">{t('sources')}</h2>
        <ul className="ts-card divide-y divide-line">
          {(operator.sourceUrls ?? []).map((url) => (
            <li key={url}><a href={httpHref(url)} target="_blank" rel="noopener noreferrer nofollow" className="flex min-h-target items-center break-all px-4 py-2 text-sm">{url}</a></li>
          ))}
        </ul>
      </section>
    </div>
  );
}
