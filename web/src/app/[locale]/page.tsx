import { alternates } from '@/lib/seo';
import { getTranslations, setRequestLocale } from 'next-intl/server';
import { Combobox } from '@/components/Combobox';
import { byScope } from '@/components/Scope';
import { Photo, Price } from '@/components/ui';
import { Link } from '@/i18n/navigation';
import { api } from '@/lib/api';
import { dayMonth, num, weekday } from '@/lib/format';
import { destinationOptions } from '@/lib/options';

export const dynamic = 'force-dynamic';

export async function generateMetadata({ params }: { params: Promise<{ locale: string }> }) {
  return { alternates: alternates((await params).locale) };
}

export default async function Home({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  setRequestLocale(locale);
  const [t, tt, ts, result, destinations, operators] = await Promise.all([
    getTranslations('home'), getTranslations('tour'), getTranslations('scope'), api.search({ sort: 'DEPARTURE' }), api.destinations(), api.operators(),
  ]);
  const months = [...new Set(destinations.flatMap((d) => d.months.map((m) => m.month)))].sort();
  const name = (d: { name: string; nameBn?: string }) => (locale === 'bn' && d.nameBn) || d.name;
  const departureCount = result.items.reduce((sum, i) => sum + i.upcomingDepartureCount, 0);

  return (
    <>
      <section className="wrap flex flex-col gap-8 pt-8 md:pt-16">
        <div className="flex flex-col justify-between gap-6 md:flex-row md:items-end">
          <div className="flex max-w-3xl flex-col gap-4">
            <span className="ts-label !text-accent-ink">{t('eyebrow')}</span>
            <h1 className="font-display text-[32px] font-extrabold leading-[1.05] tracking-tight md:text-[64px] md:leading-[.98] lg:text-[76px]">{t('title')}</h1>
          </div>
          <p className="max-w-sm text-[17px] leading-relaxed text-ink-secondary">{t('lead')}</p>
        </div>
        <div className="relative">
          <Photo places={['hero']} caption={t('heroShot')} priority sizes="(max-width: 1280px) 100vw, 1200px" className="h-52 rounded-hero md:h-[440px] [&>span]:!bottom-auto [&>span]:top-3" />
          <form action={`/${locale}/search`} className="ts-card ts-raised relative -mt-8 grid gap-2 p-3 md:absolute md:inset-x-10 md:-bottom-11 md:mt-0 md:grid-cols-[1fr_1fr_1fr_auto]">
            <div className="flex flex-col gap-1 text-xs font-semibold text-ink-muted">{t('where')}
              <Combobox name="destination" placeholder={t('anywhere')} empty={t('noPlace')}
                options={destinationOptions(destinations, locale, (d) => t('destinationCounts', { tours: d.tourCount, departures: d.departureCount }))} />
            </div>
            <label className="flex flex-col gap-1 text-xs font-semibold text-ink-muted">{t('when')}
              <select name="month" className="field">
                <option value="">{t('anyTime')}</option>
                {months.map((m) => <option key={m} value={m}>{new Intl.DateTimeFormat(locale === 'bn' ? 'bn-IN' : 'en-IN', { month: 'long', year: 'numeric' }).format(new Date(`${m}-15`))}</option>)}
              </select>
            </label>
            <label className="flex flex-col gap-1 text-xs font-semibold text-ink-muted">{t('length')}
              <select name="maxDays" className="field">
                <option value="">{t('anyLength')}</option>
                {[7, 10, 14].map((d) => <option key={d} value={d}>{t('upToDays', { count: d })}</option>)}
              </select>
            </label>
            <button className="ts-btn ts-btn--primary self-end !min-h-target-lg">{t('compare')}</button>
          </form>
        </div>
        <div className="flex flex-wrap gap-x-7 gap-y-3 text-sm text-ink-secondary md:pt-14">
          <span>✓ {t('trustBasis')}</span>
          <span>✓ {t('trustSource')}</span>
          <span>✓ {t('trustContact')}</span>
          <span className="ts-data text-xs text-ink-muted md:ml-auto">{t('counts', { tours: result.totalItems, departures: departureCount, operators: operators.length })}</span>
        </div>
      </section>

      {byScope(destinations).map(({ scope, items }) => (
        <section key={scope} className="wrap flex flex-col gap-6 pt-section-sm md:pt-section">
          <div className="flex flex-wrap items-end justify-between gap-3">
            <h2 className="font-display text-[22px] font-extrabold md:text-[44px]">{ts(`heading_${scope}`)}</h2>
            <span className="flex gap-5">
              <Link href={`/search?scope=${scope}`} className="flex min-h-target items-center font-semibold">{t('compare')} →</Link>
              <Link href={`/destinations#${scope.toLowerCase()}`} className="flex min-h-target items-center font-semibold">{t('allDestinations')} →</Link>
            </span>
          </div>
          <div className="grid grid-cols-2 gap-4 lg:grid-cols-4 lg:gap-6">
            {items.slice(0, 4).map((d) => (
              <Link key={d.slug} href={`/destinations/${d.slug}`} className="flex flex-col gap-3 !text-ink">
                <Photo places={[d.slug]} caption={name(d)} className="aspect-[4/5] rounded-card" sizes="(max-width: 1024px) 50vw, 300px" />
                <span className="font-display text-xl font-semibold md:text-[26px]">{name(d)}</span>
                <span className="text-sm text-ink-muted">{t('destinationCounts', { tours: d.tourCount, departures: d.departureCount })}</span>
              </Link>
            ))}
          </div>
        </section>
      ))}

      <section className="wrap flex flex-col gap-6 pt-section-sm md:pt-section">
        <h2 className="font-display text-[22px] font-extrabold md:text-[44px]">{t('upcomingTitle')}</h2>
        <div className="ts-card divide-y divide-line">
          {result.items.slice(0, 8).map((i) => (
            <Link key={i.slug} href={`/tours/${i.slug}?from=home`} className="grid grid-cols-[72px_1fr] items-center gap-4 p-4 !text-ink md:grid-cols-[110px_1fr_240px]">
              <span className="flex flex-col"><span className="ts-data text-[17px] font-semibold">{dayMonth(i.nextDepartureDate!, locale)}</span><span className="text-xs text-ink-muted">{weekday(i.nextDepartureDate!, locale)}</span></span>
              <span className="min-w-0"><span className="block font-semibold">{i.name}</span><span className="block text-[15px] font-bold text-brand">{i.operatorName}</span><span className="block text-sm text-ink-muted">{tt('days', { count: i.durationDays })}</span></span>
              <span className="col-start-2 md:col-start-3 md:justify-self-end"><Price price={i.nextTwinPrice} size="row" /></span>
            </Link>
          ))}
        </div>
        <Link href="/search?sort=DEPARTURE" className="ts-btn ts-btn--secondary self-start">{t('seeAll', { count: num(result.totalItems, locale) })}</Link>
      </section>

      <section className="wrap grid gap-8 pt-section-sm md:grid-cols-3 md:pt-section">
        {([1, 2, 3] as const).map((n) => (
          <div key={n} className="flex flex-col gap-2">
            <span className="ts-label">{num(n, locale)}</span>
            <h3 className="font-display text-xl font-semibold">{t(`how${n}Title`)}</h3>
            <p className="text-ink-secondary">{t(`how${n}Text`)}</p>
          </div>
        ))}
      </section>
    </>
  );
}
