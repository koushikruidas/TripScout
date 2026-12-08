import { useLocale, useTranslations } from 'next-intl';
import { Link } from '@/i18n/navigation';
import type { Departure } from '@/lib/api';
import { dayNumber, money, monthName, weekdayShort } from '@/lib/format';

/**
 * A tour's departure dates, one month at a time, so a long season stays short on screen (DESIGN.md §4.7).
 * Plain links: choosing a month selects its first date. A price shows on each date only when the month's prices differ.
 */
export function DateGrid({ departures, selected, href, priceOf }: {
  departures: Departure[]; selected: Departure; href: (date: string) => string; priceOf: (date: string) => number | undefined;
}) {
  const locale = useLocale();
  const t = useTranslations('availability');
  const tt = useTranslations('tour');
  const months = [...new Set(departures.map((d) => d.date.slice(0, 7)))];
  const month = selected.date.slice(0, 7);
  const shown = departures.filter((d) => d.date.startsWith(month));
  const pricesDiffer = new Set(shown.map((d) => priceOf(d.date))).size > 1;
  const note = (d: Departure) => d.status === 'SOLD_OUT' ? t('soldOut') : d.status === 'CANCELLED' ? t('cancelled')
    : d.sourcePresence === 'NOT_IN_LATEST_RETAINED' ? t('askNotInLatest') : '';
  return (
    <div className="flex flex-col gap-3">
      {months.length > 1 && (
        <nav aria-label={tt('months')} className="flex flex-wrap gap-2">
          {months.map((m) => (
            <Link key={m} href={href(departures.find((d) => d.date.startsWith(m))!.date)} scroll={false} aria-current={m === month}
              className={`ts-btn !px-4 ${m === month ? 'ts-btn--primary !text-white' : 'ts-btn--quiet !text-ink'}`}>
              {monthName(m, locale)}
            </Link>
          ))}
        </nav>
      )}
      <ul className={`grid gap-2 ${pricesDiffer ? 'grid-cols-3 sm:grid-cols-4 xl:grid-cols-6' : 'grid-cols-4 sm:grid-cols-6 xl:grid-cols-8'}`}>
        {shown.map((d) => {
          const price = priceOf(d.date);
          const muted = d.status === 'SOLD_OUT' || d.status === 'CANCELLED';
          return (
            <li key={d.id}>
              <Link href={href(d.date)} scroll={false} aria-current={d.date === selected.date}
                className={`flex h-full min-h-[64px] flex-col items-center justify-center rounded-[14px] px-1 py-2 text-center ${muted ? 'bg-mist !text-ink-muted' : '!text-ink'} ${d.date === selected.date ? 'border-2 border-brand shadow-raised' : 'border border-line'}`}>
                <span className={`ts-data text-[19px] font-semibold ${d.status === 'CANCELLED' ? 'text-critical line-through' : ''}`}>{dayNumber(d.date, locale)}</span>
                <span className="text-xs text-ink-muted">{weekdayShort(d.date, locale)}</span>
                {pricesDiffer && <span className="ts-data text-xs font-semibold">{price === undefined ? '—' : money(price, locale)}</span>}
                {note(d) && <span className="text-xs text-ink-secondary">{note(d)}</span>}
              </Link>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
