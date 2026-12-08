import { alternates } from '@/lib/seo';
import { getTranslations, setRequestLocale } from 'next-intl/server';
import { notFound } from 'next/navigation';
import { TourCard } from '@/components/TourCard';
import { Photo } from '@/components/ui';
import { Link } from '@/i18n/navigation';
import { api } from '@/lib/api';
import { searchContext } from '@/lib/context';
import { monthName, num } from '@/lib/format';

export const dynamic = 'force-dynamic';

export async function generateMetadata({ params }: { params: Promise<{ locale: string; slug: string }> }) {
  const { locale, slug } = await params;
  setRequestLocale(locale);
  const destination = (await api.destinations()).find((d) => d.slug === slug);
  return destination ? { title: (locale === 'bn' && destination.nameBn) || destination.name, alternates: alternates(locale, `/destinations/${slug}`) } : {};
}

export default async function DestinationPage({ params }: { params: Promise<{ locale: string; slug: string }> }) {
  const { locale, slug } = await params;
  setRequestLocale(locale);
  const destination = (await api.destinations()).find((d) => d.slug === slug);
  if (!destination) notFound(); // only places with meaningful listings get a page
  const [t, result] = await Promise.all([getTranslations('destination'), api.search({ destination: slug, sort: 'DEPARTURE' })]);
  const name = (locale === 'bn' && destination.nameBn) || destination.name;
  const peak = Math.max(...destination.months.map((m) => m.departures));
  const operators = [...new Map(result.items.map((i) => [i.operatorSlug!, i.operatorName])).entries()];
  return (
    <div className="wrap flex flex-col gap-10 pt-8">
      <nav aria-label={t('allDestinations')} className="-mb-4">
        <Link href="/destinations" className="ts-btn ts-btn--secondary">← {t('allDestinations')}</Link>
      </nav>
      <header className="flex flex-col gap-4">
        <Photo places={[destination.slug]} caption={name} priority sizes="100vw" className="h-52 rounded-hero md:h-[420px]" />
        <h1 className="font-display text-[32px] font-extrabold md:text-[60px]">{name}</h1>
        <p className="text-ink-secondary">{t('summary', { tours: result.totalItems, departures: destination.departureCount, operators: operators.length })}</p>
      </header>
      <section className="flex flex-col gap-4">
        <h2 className="font-display text-[22px] font-extrabold md:text-3xl">{t('when')}</h2>
        <ul className="ts-card flex flex-col gap-2 p-5">
          {destination.months.map((m) => (
            <li key={m.month}>
              <Link href={`/search?destination=${slug}&month=${m.month}`} className="grid min-h-target grid-cols-[90px_1fr_32px] items-center gap-3 !text-ink">
                <span className="ts-data text-sm">{monthName(m.month, locale)}</span>
                <span className="h-3 rounded-full bg-brand" style={{ width: `${(m.departures / peak) * 100}%` }} aria-hidden="true" />
                <span className="ts-data text-right text-sm">{num(m.departures, locale)}</span>
              </Link>
            </li>
          ))}
        </ul>
      </section>
      <section className="flex flex-col gap-3">
        <h2 className="font-display text-[22px] font-extrabold md:text-3xl">{t('tours')}</h2>
        {result.items.map((tour) => <TourCard key={tour.slug} tour={tour} context={searchContext({ from: 'destination', destination: slug })} />)}
      </section>
      <section className="flex flex-col gap-3">
        <h2 className="font-display text-[22px] font-extrabold md:text-3xl">{t('operators')}</h2>
        <p className="text-sm text-ink-muted">{t('listedOnly')}</p>
        <div className="flex flex-wrap gap-2">
          {operators.map(([id, label]) => <Link key={id} href={`/operators/${id}`} className="ts-btn ts-btn--quiet">{label}</Link>)}
        </div>
      </section>
    </div>
  );
}
