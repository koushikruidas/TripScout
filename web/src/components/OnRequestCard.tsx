import { useLocale, useTranslations } from 'next-intl';
import { Link } from '@/i18n/navigation';
import type { OnRequestTour } from '@/lib/api';
import { money, shortDate } from '@/lib/format';
import { Includes, Photo } from './ui';

/** A tour its operator publishes without a date: clearly marked, never mixed with dated tours or ranked by price. */
export function OnRequestCard({ tour, context = '' }: { tour: OnRequestTour; context?: string }) {
  const href = `/tours/${tour.slug}${context ? `?${context}` : ''}`;
  const t = useTranslations('onRequest');
  const tt = useTranslations('tour');
  const tp = useTranslations('price');
  const locale = useLocale();
  const names = tour.places.map((p) => (locale === 'bn' && p.nameBn) || p.name);
  return (
    <article className="ts-card flex flex-col gap-4 p-4 md:flex-row">
      <Photo places={tour.places.map((p) => p.slug)} caption={names[0] ?? ''} sizes="(max-width: 768px) 100vw, 230px" className="h-44 rounded-photo md:h-auto md:min-h-[190px] md:w-[230px] md:shrink-0" />
      <div className="flex min-w-0 flex-1 flex-col gap-2">
        <span className="text-xs text-ink-muted">{tour.operatorName}{tour.lastCheckedAt && <> · {tt('checked', { date: shortDate(tour.lastCheckedAt, locale) })}</>}</span>
        <h3 className="font-display text-[22px] font-semibold leading-tight md:text-[25px]"><Link href={href} className="!text-ink">{tour.name}</Link></h3>
        <span className="text-sm text-ink-secondary">{tt('days', { count: tour.durationDays })} · {names.join(', ')}</span>
        <span className="ts-av ts-av--ask w-fit">{t('badge')}</span>
      </div>
      <div className="flex flex-col justify-between gap-3 border-t border-line pt-3 md:w-[250px] md:shrink-0 md:border-l md:border-t-0 md:pl-4 md:pt-0">
        {tour.price ? (
          <span className="flex flex-col gap-1">
            <span className="ts-data text-2xl font-semibold">{money(tour.price.amountMinor, locale)}</span>
            <span className="text-xs text-ink-muted">{tp('perAdultTwin')}</span>
            {tour.triplePrice && <span className="text-sm text-ink-secondary">{tp('tripleRoom', { price: money(tour.triplePrice.amountMinor, locale) })}</span>}
            <Includes price={{ taxStatus: tour.taxStatus ?? 'UNKNOWN', transportFareStatus: tour.transportFareStatus ?? 'UNKNOWN' }} />
          </span>
        ) : <span className="text-sm text-ink-muted">{t('priceOnRequest')}</span>}
        <Link href={href} className="ts-btn ts-btn--primary" style={{ color: '#fff' }}>{tt('view')}</Link>
      </div>
    </article>
  );
}
