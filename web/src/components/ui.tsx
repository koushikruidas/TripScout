import { useLocale, useTranslations } from 'next-intl';
import type { Contact, Departure } from '@/lib/api';
import { dayMonth, httpHref, money, telHref } from '@/lib/format';
import { PHOTOS } from '@/lib/photos';
import { priceNotes, type Priced } from '@/lib/price';
import { Picture } from './Picture';

export const initialsOf = (name: string) => name.split(' ').map((w) => w[0]).slice(0, 2).join('');

/** Who runs the tour. Tours come from many operators, so the name is never small print. */
export function Operator({ name, detail }: { name: string; detail?: string }) {
  return (
    <span className="flex items-center gap-3">
      <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-brand-tint text-sm font-bold text-brand" aria-hidden="true">{initialsOf(name)}</span>
      <span className="flex min-w-0 flex-col">
        <span className="text-[17px] font-bold leading-snug text-brand">{name}</span>
        {detail && <span className="text-xs text-ink-muted">{detail}</span>}
      </span>
    </span>
  );
}

/** What a price includes, in words. Anything the source doesn't state is something to ask the operator. */
export function Includes({ price, className = 'text-xs text-ink-muted' }: { price: Priced; className?: string }) {
  const t = useTranslations('price');
  return (
    <span className={className}>
      {priceNotes(price).map((n) => t(n)).join(' · ')}{price.transportNote ? ` (${price.transportNote})` : ''}
    </span>
  );
}

/** "compact" is for tight lists next to a panel that already spells out the inclusions. */
export function Price({ price, size = 'card' }: { price?: (Priced & { price: { amountMinor: number }; triplePrice?: { amountMinor: number } }) | null; size?: 'card' | 'row' | 'compact' }) {
  const t = useTranslations('price');
  const locale = useLocale();
  if (!price) return <span className="text-sm text-ink-muted">{t('unavailable')}</span>;
  return (
    <span className="flex flex-col gap-1">
      <span className={`ts-data font-semibold ${size === 'card' ? 'text-2xl' : 'text-lg'}`}>{money(price.price.amountMinor, locale)}</span>
      {size === 'card' && <span className="text-xs text-ink-muted">{t('perAdultTwin')}</span>}
      {size === 'card' && price.triplePrice && <span className="text-sm text-ink-secondary">{t('tripleRoom', { price: money(price.triplePrice.amountMinor, locale) })}</span>}
      {size !== 'compact' && <Includes price={price} />}
    </span>
  );
}

export function Availability({ departure }: { departure: Departure }) {
  const t = useTranslations('availability');
  const retained = departure.sourcePresence === 'NOT_IN_LATEST_RETAINED';
  if (departure.status === 'SOLD_OUT') return <span className="ts-av ts-av--sold">{t('soldOut')}</span>;
  if (departure.status === 'CANCELLED') return <span className="ts-av ts-av--cancelled">{t('cancelled')}</span>;
  return <span className="ts-av ts-av--ask">{retained ? t('askNotInLatest') : t('ask')}</span>;
}

export function DateChips({ departures, max = 4 }: { departures: Departure[]; max?: number }) {
  const locale = useLocale();
  const t = useTranslations('tour');
  return (
    <span className="flex flex-wrap gap-2">
      {departures.slice(0, max).map((d) => <span key={d.id} className="ts-av ts-av--ask ts-data">{dayMonth(d.date, locale)}</span>)}
      {departures.length > max && <span className="self-center text-xs text-ink-muted">{t('moreDates', { count: departures.length - max })}</span>}
    </span>
  );
}

/** Shows the picture for the first of these places that has one, otherwise a plain labelled slot. */
export function Photo({ places, caption, className = '', priority = false, sizes = '(max-width: 768px) 100vw, 33vw' }:
  { places: string[]; caption: string; className?: string; priority?: boolean; sizes?: string }) {
  const t = useTranslations('common');
  const slug = places.find((p) => PHOTOS.has(p));
  if (!slug) return <span className={`photo ${className}`} role="img" aria-label={caption}><span>{t('photo')} · {caption}</span></span>;
  // Keyed by file so that a different picture starts again with the placeholder.
  return <Picture key={slug} frame={className} src={`/photos/${slug}.jpg`} alt={t('illustrationOf', { place: caption })} fill sizes={sizes} priority={priority} />;
}

export function ContactButtons({ operator, contacts }: { operator: string; contacts: Contact[] }) {
  const t = useTranslations('contact');
  // Prefer a single number over a compound "…/…" one. No WhatsApp number is verified, so none is offered.
  const phones = contacts.filter((c) => c.type === 'PHONE');
  const phone = phones.find((c) => !c.value.includes('/')) ?? phones[0];
  const site = contacts.find((c) => c.type === 'WEBSITE');
  return (
    <div className="flex flex-col gap-2">
      {phone && <a className="ts-btn ts-btn--primary !min-h-target-lg" style={{ color: '#fff' }} href={telHref(phone.value)}>{t('call', { operator })}</a>}
      {phone && <span className="ts-data text-center text-sm text-ink-secondary">{phone.value}</span>}
      {site && <a className="ts-btn ts-btn--secondary" href={httpHref(site.value)} target="_blank" rel="noopener noreferrer nofollow">{t('website')}</a>}
      {!phone && !site && <span className="text-sm text-ink-muted">{t('none')}</span>}
      <p className="text-center text-xs text-ink-muted">{t('bookDirect')}</p>
    </div>
  );
}
