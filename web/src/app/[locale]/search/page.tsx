import { alternates } from '@/lib/seo';
import { getTranslations, setRequestLocale } from 'next-intl/server';
import { Combobox } from '@/components/Combobox';
import { ScopeTabs, toScope } from '@/components/Scope';
import { TourCard } from '@/components/TourCard';
import { Link } from '@/i18n/navigation';
import { api, type SearchItem } from '@/lib/api';
import { searchContext } from '@/lib/context';
import { monthName, num } from '@/lib/format';
import { destinationOptions, operatorOptions } from '@/lib/options';

type Query = Partial<Record<'destination' | 'month' | 'operator' | 'maxDays' | 'sort' | 'scope', string>>;

export async function generateMetadata({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  const t = await getTranslations({ locale, namespace: 'search' });
  return { title: t('title'), alternates: alternates(locale, '/search') };
}

export default async function Search({ params, searchParams }: { params: Promise<{ locale: string }>; searchParams: Promise<Query> }) {
  const { locale } = await params;
  setRequestLocale(locale);
  const query = await searchParams;
  const clean = (v: string | undefined, pattern: RegExp) => (v && pattern.test(v) ? v : undefined);
  const filters = {
    destination: query.destination?.slice(0, 80),
    month: clean(query.month, /^\d{4}-(0[1-9]|1[0-2])$/),
    operator: query.operator?.slice(0, 80),
    maxDays: clean(query.maxDays, /^[1-9]\d?$/),
    scope: toScope(query.scope),
  };
  const sort = query.sort === 'DEPARTURE' ? 'DEPARTURE' : 'PRICE';
  const [t, result, destinations, operators] = await Promise.all([
    getTranslations('search'), api.search({ ...filters, sort: 'DEPARTURE' }), api.destinations(), api.operators(),
  ]);
  const months = [...new Set(destinations.flatMap((d) => d.months.map((m) => m.month)))].sort();
  const price = (i: SearchItem) => i.twinPrice?.price.amountMinor ?? Infinity;
  const tours = [...result.items].sort(sort === 'PRICE' ? (a, b) => price(a) - price(b)
    : (a, b) => a.nextDepartureDate!.localeCompare(b.nextDepartureDate!));

  const form = (
    <form action={`/${locale}/search`} className="flex flex-col gap-4">
      {(['destination', 'operator'] as const).map((key) => (
        <div key={key} className="flex flex-col gap-1 text-sm font-semibold text-ink-secondary">{t(`filter_${key}`)}
          <Combobox key={filters[key] ?? ''} name={key} defaultValue={filters[key]} placeholder={t('typeToSearch')} empty={t('noMatch')}
            options={key === 'destination' ? destinationOptions(destinations, locale, (d) => num(d.tourCount, locale)) : operatorOptions(operators)} />
        </div>
      ))}
      {([
        ['month', months.map((m) => [m, monthName(m, locale)])],
        ['maxDays', [7, 10, 14].map((d) => [String(d), t('upToDays', { count: d })])],
      ] as [keyof typeof filters, string[][]][]).map(([key, options]) => (
        <label key={key} className="flex flex-col gap-1 text-sm font-semibold text-ink-secondary">{t(`filter_${key}`)}
          <select name={key} defaultValue={filters[key] ?? ''} className="field">
            <option value="">{t('any')}</option>
            {options.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
          </select>
        </label>
      ))}
      <label className="flex flex-col gap-1 text-sm font-semibold text-ink-secondary">{t('sort')}
        <select name="sort" defaultValue={sort} className="field">
          <option value="PRICE">{t('sortPrice')}</option>
          <option value="DEPARTURE">{t('sortDate')}</option>
        </select>
      </label>
      {filters.scope && <input type="hidden" name="scope" value={filters.scope} />}
      <button className="ts-btn ts-btn--primary">{t('apply')}</button>
      <Link href="/search" className="flex min-h-target items-center justify-center text-sm font-semibold">{t('clear')}</Link>
    </form>
  );

  return (
    <div className="wrap grid gap-6 pt-6 md:grid-cols-[260px_1fr] md:gap-8 md:pt-10">
      <aside className="hidden self-start rounded-card bg-mist p-5 md:block">{form}</aside>
      <details className="rounded-card bg-mist p-4 md:hidden">
        <summary className="flex min-h-target cursor-pointer items-center font-semibold">{t('filters')}</summary>
        <div className="pt-3">{form}</div>
      </details>
      <div className="flex min-w-0 flex-col gap-6">
        <div className="flex flex-col gap-2">
          <h1 className="font-display text-[32px] font-extrabold md:text-[44px]">{t('results', { count: result.totalItems })}</h1>
          <p className="text-sm text-ink-muted">{t('listedNote')}</p>
        </div>
        <ScopeTabs current={filters.scope} href={(scope) => {
          // A chosen destination belongs to one side, so switching sides drops it.
          const next = searchContext({ ...filters, destination: undefined, scope, sort });
          return `/search?${next}`;
        }} />
        <p className="rounded-control border border-line px-4 py-3 text-sm">{t('priceNote')}</p>
        {result.totalItems === 0 && <p className="text-ink-secondary">{t('none')}</p>}
        {tours.map((tour) => <TourCard key={tour.slug} tour={tour} context={searchContext({ ...filters, sort })} />)}
        <Link href="/on-request" className="ts-btn ts-btn--quiet w-fit">{(await getTranslations('onRequest'))('browse')}</Link>
      </div>
    </div>
  );
}
