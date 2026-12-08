import { alternates } from '@/lib/seo';
import { getTranslations, setRequestLocale } from 'next-intl/server';
import { notFound } from 'next/navigation';
import { GoogleListing } from '@/components/GoogleListing';
import { OnRequestCard } from '@/components/OnRequestCard';
import { byScope } from '@/components/Scope';
import { TourCard } from '@/components/TourCard';
import { ContactButtons } from '@/components/ui';
import { Link } from '@/i18n/navigation';
import { api } from '@/lib/api';
import { searchContext } from '@/lib/context';
import { httpHref, monthName, shortDate } from '@/lib/format';
import { operatorFilters, withQuery } from '@/lib/operatorFilters';

export const dynamic = 'force-dynamic';

export async function generateMetadata({ params }: { params: Promise<{ locale: string; slug: string }> }) {
  const { locale, slug } = await params;
  setRequestLocale(locale);
  const operator = (await api.operators()).find((o) => o.slug === slug);
  return operator ? { title: operator.name, alternates: alternates(locale, `/operators/${slug}`) } : {};
}

export default async function OperatorPage({ params, searchParams }:
  { params: Promise<{ locale: string; slug: string }>; searchParams: Promise<Record<string, string | undefined>> }) {
  const { locale, slug } = await params;
  setRequestLocale(locale);
  const filters = operatorFilters(await searchParams);
  const { destination, month } = filters;
  const operator = (await api.operators()).find((o) => o.slug === slug);
  if (!operator) notFound();
  const [t, tr, ts, result, undated, destinations] = await Promise.all([
    getTranslations('operator'), getTranslations('onRequest'), getTranslations('scope'), api.search({ operator: slug, destination, month, sort: 'DEPARTURE' }),
    api.onRequest(slug), api.destinations(),
  ]);
  const onRequest = month ? [] : undated.filter((o) => !destination || o.places.some((p) => p.slug === destination));
  const place = destinations.find((d) => d.slug === destination);
  const filterText = [place && ((locale === 'bn' && place.nameBn) || place.name), month && monthName(month, locale)].filter(Boolean).join(' · ');
  const context = searchContext({ from: 'operator', operator: slug, ...filters });
  const initials = operator.name.split(' ').map((w) => w[0]).slice(0, 2).join('');
  return (
    <div className="wrap flex flex-col gap-10 pt-8">
      <nav aria-label={t('allOperators')} className="-mb-4">
        <Link href={withQuery('/operators', filters)} className="ts-btn ts-btn--secondary">← {t('allOperators')}</Link>
      </nav>
      <header className="grid gap-6 lg:grid-cols-[1fr_360px]">
        <div className="flex items-start gap-4">
          <span className="flex h-16 w-16 shrink-0 items-center justify-center rounded-full bg-brand-tint font-display text-xl font-extrabold text-brand" aria-hidden="true">{initials}</span>
          <div className="flex flex-col gap-2">
            <h1 className="font-display text-[32px] font-extrabold leading-tight md:text-[52px]">{operator.name}</h1>
            <p className="text-ink-secondary">{t('summary', { count: operator.tourCount })}</p>
            {!!operator.onRequestCount && <p className="text-sm text-ink-secondary">{t('onRequestCount', { count: operator.onRequestCount })}</p>}
            {operator.lastCheckedAt && <p className="text-sm text-ink-muted">{t('checked', { date: shortDate(operator.lastCheckedAt, locale) })}</p>}
          </div>
        </div>
        <div className="ts-card ts-raised p-5"><ContactButtons operator={operator.name} contacts={operator.contacts} /></div>
      </header>
      {operator.googlePlaceId && process.env.GOOGLE_MAPS_BROWSER_KEY && (
        <GoogleListing apiKey={process.env.GOOGLE_MAPS_BROWSER_KEY} placeId={operator.googlePlaceId} name={operator.name} />
      )}
      {(destination || month) && (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-control bg-mist px-4 py-2">
          <p className="text-sm">{t('filteredBy', { filters: filterText })}</p>
          <Link href={`/operators/${slug}`} className="flex min-h-target items-center text-sm font-semibold underline underline-offset-4">{t('showAll')}</Link>
        </div>
      )}
      {result.items.length + onRequest.length === 0 && <p className="text-ink-secondary">{t('noneForFilter')}</p>}
      {byScope(result.items).map(({ scope, items }) => (
        <section key={scope} className="flex flex-col gap-3">
          <h2 className="font-display text-[22px] font-extrabold md:text-3xl">{ts(`heading_${scope}`)}</h2>
          {items.map((tour) => <TourCard key={tour.slug} tour={tour} context={context} />)}
        </section>
      ))}
      {onRequest.length > 0 && (
        <section className="flex flex-col gap-3">
          <h2 className="font-display text-[22px] font-extrabold md:text-3xl">{tr('title')}</h2>
          <p className="text-sm text-ink-muted">{tr('lead')}</p>
          {byScope(onRequest).map(({ scope, items }) => (
            <div key={scope} className="flex flex-col gap-3">
              <h3 className="font-display text-xl font-semibold">{ts(scope)}</h3>
              {items.map((tour) => <OnRequestCard key={tour.slug} tour={tour} context={context} />)}
            </div>
          ))}
        </section>
      )}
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
