import { alternates } from '@/lib/seo';
import { getTranslations, setRequestLocale } from 'next-intl/server';
import { Combobox } from '@/components/Combobox';
import { GoogleRating } from '@/components/GoogleListing';
import { Link } from '@/i18n/navigation';
import { api } from '@/lib/api';
import { monthName, num, shortDate } from '@/lib/format';
import { operatorFilters, withQuery } from '@/lib/operatorFilters';
import { destinationOptions } from '@/lib/options';

export const dynamic = 'force-dynamic';

export async function generateMetadata({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  const t = await getTranslations({ locale, namespace: 'operator' });
  return { title: t('listTitle'), alternates: alternates(locale, '/operators') };
}

type Props = { params: Promise<{ locale: string }>; searchParams: Promise<Record<string, string | undefined>> };

export default async function OperatorsPage({ params, searchParams }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  const filters = operatorFilters(await searchParams);
  const { destination, month, sort } = filters;
  // Destination and month are matched together on the same departure, exactly as in tour search.
  const [t, ts, operators, destinations, result, onRequest] = await Promise.all([
    getTranslations('operator'), getTranslations('search'), api.operators(), api.destinations(),
    api.search({ destination, month, sort: 'DEPARTURE' }), api.onRequest(),
  ]);
  const months = [...new Set(destinations.flatMap((d) => d.months.map((m) => m.month)))].sort();
  const filtered = !!(destination || month);

  const rows = operators.map((operator) => {
    const dated = result.items.filter((i) => i.operatorSlug === operator.slug);
    // A tour without dates can't be in a chosen month.
    const undated = month ? [] : onRequest.filter((o) => o.operatorSlug === operator.slug && (!destination || o.places.some((p) => p.slug === destination)));
    return { operator, dated: dated.length, undated: undated.length, next: dated.map((i) => i.nextDepartureDate!).sort()[0] };
  }).filter((r) => !filtered || r.dated + r.undated > 0);

  // Ratings are drawn only by Google's component, so the list isn't ordered by them (product owner, 2026-11-29).
  rows.sort((a, b) => (sort === 'TOURS' ? b.dated + b.undated - (a.dated + a.undated)
    : sort === 'DEPARTURE' ? (a.next ?? '9999').localeCompare(b.next ?? '9999') : 0)
    || a.operator.name.localeCompare(b.operator.name, locale));

  const card = ({ operator, dated, undated, next }: (typeof rows)[number]) => (
      <li key={operator.slug} className="ts-card flex flex-col gap-3 p-5">
        <div className="flex items-start gap-4">
          <span className="flex h-14 w-14 shrink-0 items-center justify-center rounded-full bg-brand-tint font-display text-lg font-extrabold text-brand" aria-hidden="true">
            {operator.name.split(' ').map((w) => w[0]).slice(0, 2).join('')}
          </span>
          <div className="flex flex-col gap-1">
            <h2 className="font-display text-[22px] font-extrabold leading-snug">{operator.name}</h2>
            <p className="text-ink-secondary">{t(filtered ? 'matching' : 'summary', { count: dated })}</p>
            {!!undated && <p className="text-sm text-ink-secondary">{t('onRequestCount', { count: undated })}</p>}
            {next && <p className="text-sm text-ink-secondary">{t('next', { date: shortDate(next, locale) })}</p>}
            {operator.lastCheckedAt && <p className="text-sm text-ink-muted">{t('checked', { date: shortDate(operator.lastCheckedAt, locale) })}</p>}
          </div>
        </div>
        {operator.googlePlaceId && process.env.GOOGLE_MAPS_BROWSER_KEY && (
          <GoogleRating apiKey={process.env.GOOGLE_MAPS_BROWSER_KEY} placeId={operator.googlePlaceId} name={operator.name} />
        )}
        <Link href={withQuery(`/operators/${operator.slug}`, filters)} className="ts-btn ts-btn--secondary mt-auto">{t('viewTours')}</Link>
      </li>
  );

  const form = (
    <form action={`/${locale}/operators`} className="grid items-end gap-3 md:grid-cols-[1.4fr_1fr_1fr_auto]">
      <div className="flex flex-col gap-1 text-sm font-semibold text-ink-secondary">{t('goesTo')}
        <Combobox key={destination ?? ''} name="destination" defaultValue={destination} placeholder={ts('typeToSearch')} empty={ts('noMatch')}
          options={destinationOptions(destinations, locale, (d) => num(d.tourCount, locale))} />
      </div>
      <label className="flex flex-col gap-1 text-sm font-semibold text-ink-secondary">{ts('filter_month')}
        <select key={month ?? ''} name="month" defaultValue={month ?? ''} className="field">
          <option value="">{ts('any')}</option>
          {months.map((m) => <option key={m} value={m}>{monthName(m, locale)}</option>)}
        </select>
      </label>
      <label className="flex flex-col gap-1 text-sm font-semibold text-ink-secondary">{ts('sort')}
        <select key={sort ?? ''} name="sort" defaultValue={sort ?? ''} className="field">
          <option value="">{t('sortName')}</option>
          <option value="DEPARTURE">{ts('sortDate')}</option>
          <option value="TOURS">{t('sortTours')}</option>
        </select>
      </label>
      <button className="ts-btn ts-btn--primary">{t('apply')}</button>
    </form>
  );

  return (
    <div className="wrap flex flex-col gap-6 pt-8">
      <header className="flex flex-col gap-2">
        <h1 className="font-display text-[32px] font-extrabold leading-tight md:text-[52px]">{t('listTitle')}</h1>
        <p className="text-sm text-ink-muted">{t('listedOnly')}</p>
      </header>
      <div className="hidden rounded-card bg-mist p-4 md:block">{form}</div>
      <details className="rounded-card bg-mist p-4 md:hidden">
        <summary className="flex min-h-target cursor-pointer items-center font-semibold">{t('filterAndSort')}</summary>
        <div className="pt-3">{form}</div>
      </details>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="font-semibold" aria-live="polite">{t('count', { count: rows.length })}</p>
        {(filtered || sort) && <Link href="/operators" className="flex min-h-target items-center text-sm font-semibold underline underline-offset-4">{ts('clear')}</Link>}
      </div>
      {rows.length === 0 && <p className="text-ink-secondary">{t('noneMatch')}</p>}
      <ul className="grid gap-4 md:grid-cols-2">{rows.map(card)}</ul>
    </div>
  );
}
