import { alternates } from '@/lib/seo';
import { getTranslations, setRequestLocale } from 'next-intl/server';
import { DateGrid } from '@/components/DateGrid';
import { Availability, ContactButtons, Includes, Operator, Photo, Price } from '@/components/ui';
import { Link } from '@/i18n/navigation';
import { operatorFilters, withQuery } from '@/lib/operatorFilters';
import { api, type Fare } from '@/lib/api';
import { searchContext } from '@/lib/context';
import { dayMonth, httpHref, longDate, money, shortDate, telHref } from '@/lib/format';

type Props = { params: Promise<{ locale: string; slug: string }>; searchParams: Promise<Record<string, string | undefined>> };

export async function generateMetadata({ params }: Props) {
  const { locale, slug } = await params;
  setRequestLocale(locale);
  const [tour, t] = await Promise.all([api.tour(slug), getTranslations({ locale, namespace: 'tour' })]);
  const title = `${tour.name} · ${tour.operatorName}`;
  // Only what the operator published: name, operator and length.
  return { title, description: `${title} · ${t('days', { count: tour.durationDays })}`, alternates: alternates(locale, `/tours/${slug}`) };
}

const ORDER = ['DOUBLE', 'TRIPLE', 'SINGLE'];

export default async function Tour({ params, searchParams }: Props) {
  const { locale, slug } = await params;
  setRequestLocale(locale);
  const [t, tp, tour] = await Promise.all([getTranslations('tour'), getTranslations('price'), api.tour(slug)]);
  const query = await searchParams;
  const wanted = query.date;
  const context = searchContext(query);
  // Where "back" goes, and a way to every operator's tours for this destination.
  const came = new URLSearchParams(context);
  const destinations = await api.destinations();
  const nameOf = (id: string | null | undefined) => {
    const d = destinations.find((x) => x.slug === id);
    return d && ((locale === 'bn' && d.nameBn) || d.name);
  };
  const place = tour.places?.[0];
  const searched = nameOf(came.get('destination'));
  const operatorOnly = came.has('operator');
  // "Back" returns to the page the visitor opened this tour from; without a known one, to search.
  const from = came.get('from');
  const back = from === 'operator' && came.get('operator') === tour.operatorSlug
    // The operator page's own filters travel with the link, so they are restored too.
    ? { href: withQuery(`/operators/${tour.operatorSlug}`, operatorFilters(query)), text: t('backTo', { page: tour.operatorName }) }
    : from === 'destination' && searched ? { href: `/destinations/${came.get('destination')}`, text: t('backTo', { page: searched }) }
    : from === 'home' ? { href: '/', text: t('backHome') }
    : from === 'on-request' ? { href: '/on-request', text: t('backOnRequest') }
    : { href: context ? `/search?${context}` : '/search', text: context ? (searched ? t('backToPlace', { place: searched }) : t('backToResults')) : t('back') };
  // Offer "every operator" for the searched destination, else the tour's own, unless back already shows exactly that.
  const everyId = searched ? came.get('destination')! : place?.slug;
  const every = nameOf(everyId);
  // Not needed when back already leads to exactly that list.
  const showEvery = every && !(came.get('from') !== 'destination' && searched && !operatorOnly && !came.has('month') && !came.has('maxDays'));
  const selected = tour.departures.find((d) => d.date === wanted) ?? tour.departures[0];

  // Fares tied to one date apply to that date only; the rest apply to every date.
  const faresFor = (date?: string) => tour.fares.filter((f) => !f.departureDate || f.departureDate === date)
    .sort((a, b) => (a.passengerType === b.passengerType ? ORDER.indexOf(a.occupancy) - ORDER.indexOf(b.occupancy) : a.passengerType.localeCompare(b.passengerType)));
  const twin = (date?: string) => faresFor(date).find((f) => f.passengerType === 'ADULT' && f.occupancy === 'DOUBLE');
  const label = (f: Fare) => {
    if (f.passengerType === 'ADULT') return t(`occupancy_${f.occupancy as 'DOUBLE' | 'TRIPLE' | 'SINGLE'}`);
    const age = f.ageMin != null && f.ageMax != null ? t('ageRange', { min: f.ageMin, max: f.ageMax })
      : f.ageMax != null ? t('ageUpTo', { max: f.ageMax }) : '';
    return [t('child'), age, f.seatBasis === 'BUS_SEAT' ? t('busSeat') : ''].filter(Boolean).join(' · ');
  };
  const chosen = twin(selected?.date);
  const phone = tour.contacts.find((c) => c.type === 'PHONE' && !c.value.includes('/')) ?? tour.contacts.find((c) => c.type === 'PHONE');
  // A new itinerary starts where the numbering goes back to day 1.
  const options: (typeof tour.itinerary)[] = [];
  for (const d of tour.itinerary) {
    if (!options.length || (d.day === 1 && options[options.length - 1].at(-1)!.day > 1)) options.push([]);
    options[options.length - 1].push(d);
  }
  // One itinerary that fits the stated length can show its gaps; anything else is shown exactly as published.
  const fits = options.length === 1 && options[0].every((d, i, all) => d.day <= tour.durationDays && (i === 0 || d.day > all[i - 1].day));
  const blocks = fits
    ? [Array.from({ length: tour.durationDays }, (_, i) => tour.itinerary.find((d) => d.day === i + 1) ?? { day: i + 1, description: '' })]
    : options;

  return (
    <div className="wrap flex flex-col gap-6 pb-24 pt-6 md:pb-0">
      <nav className="flex flex-wrap items-center gap-2" aria-label={t('back')}>
        <Link href={back.href} className="ts-btn ts-btn--secondary">← {back.text}</Link>
        {showEvery && <Link href={`/search?destination=${everyId}`} className="ts-btn ts-btn--quiet">{t('everyOperator', { place: every })}</Link>}
      </nav>
      <Photo places={tour.places?.map((p) => p.slug) ?? []} caption={tour.places?.map((p) => p.name).join(', ') ?? tour.name} priority sizes="(max-width: 1280px) 100vw, 1200px" className="h-52 rounded-card md:h-[380px]" />
      <div className="grid gap-8 lg:grid-cols-[1fr_360px]">
        <div className="flex min-w-0 flex-col gap-10">
          <header className="flex flex-col gap-3">
            <span className="text-sm text-ink-muted">{tour.destination}</span>
            <h1 className="font-display text-[32px] font-extrabold leading-tight md:text-[52px]">{tour.name}</h1>
            <Link href={`/operators/${tour.operatorSlug}`} className="flex min-h-target w-fit items-center gap-3">
              <Operator name={tour.operatorName} /><span aria-hidden="true">→</span>
            </Link>
            <p className="flex flex-wrap gap-2 text-sm">
              <span className="ts-av ts-av--ask">{t('days', { count: tour.durationDays })}</span>
              {tour.durationNights != null && <span className="ts-av ts-av--ask">{t('nights', { count: tour.durationNights })}</span>}
              {tour.lastCheckedAt && <span className="ts-av ts-av--ask">{t('checked', { date: shortDate(tour.lastCheckedAt, locale) })}</span>}
            </p>
            <nav aria-label={t('onThisPage')} className="flex flex-wrap gap-2">
              <a href="#itinerary" className="ts-btn ts-btn--quiet !px-4 !text-ink">{t('dayByDay')} ↓</a>
              <a href="#departures" className="ts-btn ts-btn--quiet !px-4 !text-ink">{t('datesAndPrices')} ↓</a>
              <a href="#included" className="ts-btn ts-btn--quiet !px-4 !text-ink">{t('included')} ↓</a>
            </nav>
            <p className="text-sm text-ink-muted">{t('autoNote')}{locale === 'bn' && <> {t('translatedNote')}</>}</p>
          </header>

          <section id="itinerary" className="flex scroll-mt-4 flex-col gap-4">
            <h2 className="font-display text-[22px] font-extrabold md:text-3xl">{t('dayByDay')}</h2>
            {tour.itineraryStatus === 'UNAVAILABLE' ? (
              <p className="rounded-card border border-dashed border-line-control p-4 text-accent-ink">{t('itineraryUnavailable')}</p>
            ) : (
              <div className="flex flex-col gap-6">
                {!fits && (
                  <p className="rounded-card border border-line-control bg-mist p-4 text-sm text-ink-secondary">
                    {options.length > 1 ? t('itineraryOptions', { operator: tour.operatorName, count: options.length, days: tour.durationDays })
                      : t('itineraryDiffers', { operator: tour.operatorName, days: tour.durationDays })}
                  </p>
                )}
                {blocks.map((block, n) => (
                  <div key={n} className="flex flex-col gap-3">
                    {blocks.length > 1 && <h3 className="font-display text-lg font-semibold">{t('itineraryOption', { number: n + 1, days: block.length })}</h3>}
                    <ol className="flex flex-col">
                      {block.map((d, i) => (
                        <li key={`${d.day}-${i}`} className="relative border-l-2 border-line pb-5 pl-5">
                          <span className={`absolute -left-[7px] top-1 h-3 w-3 rounded-full ${d.description ? 'bg-brand' : 'border-2 border-dashed border-accent-ink bg-white'}`} />
                          <span className="ts-label">{t('day', { day: d.day })}{'nightStay' in d && d.nightStay ? ` · ${d.nightStay}` : ''}</span>
                          {d.description ? <p className="mt-1 text-ink-secondary">{d.description}</p>
                            : <p className="mt-1 text-accent-ink">{t('notDetailed')}</p>}
                        </li>
                      ))}
                    </ol>
                  </div>
                ))}
              </div>
            )}
          </section>

          <section id="departures" className="flex scroll-mt-4 flex-col gap-4">
            <h2 className="font-display text-[22px] font-extrabold md:text-3xl">{t('chooseDeparture')}</h2>
            <p className="text-sm text-ink-muted">{t('seatNote')}</p>
            {!selected && <p>{tour.datesOnRequest ? t('askDates') : t('noDates')}</p>}
            {selected && (
              <div className="flex flex-col gap-4">
                <DateGrid departures={tour.departures} selected={selected} priceOf={(date) => twin(date)?.price.amountMinor}
                  href={(date) => `/tours/${slug}?${context ? `${context}&` : ''}date=${date}`} />
                <div className="ts-card flex flex-col gap-3 p-5">
                  <h3 className="font-display text-xl font-semibold">{longDate(selected.date, locale)}</h3>
                  <span><Availability departure={selected} /></span>
                  {faresFor(selected.date).length === 0 && <p className="text-ink-secondary">{t('noFare')}</p>}
                  {faresFor(selected.date).map((f) => (
                    <div key={`${f.passengerType}-${f.occupancy}-${f.ageMin}-${f.ageMax}`} className="flex items-center justify-between gap-3 border-b border-line pb-2">
                      <span className="text-sm">{label(f)}</span>
                      <span className="flex items-center gap-2"><span className="ts-data font-semibold">{money(f.price.amountMinor, locale)}</span></span>
                    </div>
                  ))}
                  {chosen && (
                    <p className="text-sm text-ink-secondary">{tp('perPerson')} · <Includes price={chosen} className="" /></p>
                  )}
                </div>
              </div>
            )}
          </section>

          <section id="included" className="grid scroll-mt-4 gap-6 md:grid-cols-2">
            {([['included', tour.inclusions], ['notIncluded', tour.exclusions]] as const).map(([key, items]) => (
              <div key={key} className="flex flex-col gap-2">
                <h2 className="font-display text-xl font-semibold">{t(key)}</h2>
                {items.length === 0 ? <p className="text-sm text-ink-muted">{t('notStated')}</p>
                  : <ul className="flex flex-col gap-2 text-sm text-ink-secondary">{items.map((x) => <li key={x}>{x}</li>)}</ul>}
              </div>
            ))}
          </section>
        </div>

        <aside className="flex flex-col gap-4 lg:sticky lg:top-4 lg:self-start" id="contact">
          <div className="ts-card ts-raised flex flex-col gap-4 p-5">
            <Operator name={tour.operatorName} />
            {selected && <span className="text-sm text-ink-muted">{longDate(selected.date, locale)}</span>}
            <Price price={chosen} />
            <ContactButtons operator={tour.operatorName} contacts={tour.contacts} />
          </div>
          {tour.sourceUrl && (
            <div className="ts-card flex flex-col gap-2 p-5">
              <span className="ts-label">{t('source')}</span>
              <p className="text-sm text-ink-secondary">{t('sourceText', { operator: tour.operatorName })}</p>
              <a href={httpHref(tour.sourceUrl)} target="_blank" rel="noopener noreferrer nofollow" className="flex min-h-target items-center font-semibold">{t('openSource')} →</a>
            </div>
          )}
        </aside>
      </div>

      <div className="fixed inset-x-0 bottom-0 z-10 flex items-center justify-between gap-3 border-t border-line bg-white p-3 md:hidden">
        <a href="#departures" className="flex min-w-0 flex-col !text-ink"><span className="text-[13px] font-bold leading-snug text-brand">{tour.operatorName}</span><Price price={chosen} size="compact" />{selected && <span className="text-xs text-ink-muted">{dayMonth(selected.date, locale)} · {t('changeDate')}</span>}</a>
        {phone ? <a className="ts-btn ts-btn--primary !min-h-target-lg shrink-0 whitespace-nowrap" style={{ color: '#fff' }} href={telHref(phone.value)}>{t('contactOperator')}</a>
          : <a className="ts-btn ts-btn--primary !min-h-target-lg shrink-0 whitespace-nowrap" style={{ color: '#fff' }} href="#contact">{t('contactOperator')}</a>}
      </div>
    </div>
  );
}
