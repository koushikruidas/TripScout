import { useLocale, useTranslations } from 'next-intl';
import { Link } from '@/i18n/navigation';
import type { SearchItem } from '@/lib/api';
import { shortDate } from '@/lib/format';
import { DateChips, Photo, Price } from './ui';

export function TourCard({ tour, context = '' }: { tour: SearchItem; context?: string }) {
  const href = `/tours/${tour.slug}${context ? `?${context}` : ''}`;
  const t = useTranslations('tour');
  const locale = useLocale();
  const place = tour.places?.[0];
  const placeName = (locale === 'bn' && place?.nameBn) || place?.name || tour.destination || '';
  return (
    <article className="ts-card flex flex-col gap-4 p-4 md:flex-row">
      <Photo places={tour.places?.map((p) => p.slug) ?? []} caption={placeName} sizes="(max-width: 768px) 100vw, 230px" className="h-44 rounded-photo md:h-auto md:min-h-[190px] md:w-[230px] md:shrink-0" />
      <div className="flex min-w-0 flex-1 flex-col gap-2">
        <span className="text-xs text-ink-muted">
          {tour.operatorName}{tour.lastCheckedAt && <> · {t('checked', { date: shortDate(tour.lastCheckedAt, locale) })}</>}
        </span>
        <h3 className="font-display text-[22px] font-semibold leading-tight md:text-[25px]">
          <Link href={href} className="!text-ink">{tour.name}</Link>
        </h3>
        <span className="text-sm text-ink-secondary">
          {t('days', { count: tour.durationDays })} · {tour.places?.map((p) => (locale === 'bn' && p.nameBn) || p.name).join(', ')}
        </span>
        <DateChips departures={tour.departures ?? []} />
      </div>
      <div className="flex flex-col justify-between gap-3 border-t border-line pt-3 md:w-[250px] md:shrink-0 md:border-l md:border-t-0 md:pl-4 md:pt-0">
        <div className="flex flex-col gap-2">
          <Price price={tour.twinPrice} />
          {tour.twinPrice && <span className="text-xs text-ink-muted">{t('priceOn', { date: shortDate(tour.twinPrice.departureDate, locale) })}</span>}
        </div>
        <Link href={href} className="ts-btn ts-btn--primary" style={{ color: '#fff' }}>{t('view')}</Link>
      </div>
    </article>
  );
}
