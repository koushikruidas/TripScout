import { getTranslations, setRequestLocale } from 'next-intl/server';
import { GoogleRating } from '@/components/GoogleListing';
import { Link } from '@/i18n/navigation';
import { api } from '@/lib/api';
import { shortDate } from '@/lib/format';

export const dynamic = 'force-dynamic';

export async function generateMetadata({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  const t = await getTranslations({ locale, namespace: 'operator' });
  return { title: t('listTitle') };
}

export default async function OperatorsPage({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  setRequestLocale(locale);
  const [t, operators] = await Promise.all([getTranslations('operator'), api.operators()]);
  return (
    <div className="wrap flex flex-col gap-6 pt-8">
      <header className="flex flex-col gap-2">
        <h1 className="font-display text-[32px] font-extrabold leading-tight md:text-[52px]">{t('listTitle')}</h1>
        <p className="text-sm text-ink-muted">{t('listedOnly')}</p>
      </header>
      <ul className="grid gap-4 md:grid-cols-2">
        {operators.map((operator) => (
          <li key={operator.slug} className="ts-card flex flex-col gap-3 p-5">
            <div className="flex items-start gap-4">
              <span className="flex h-14 w-14 shrink-0 items-center justify-center rounded-full bg-brand-tint font-display text-lg font-extrabold text-brand" aria-hidden="true">
                {operator.name.split(' ').map((w) => w[0]).slice(0, 2).join('')}
              </span>
              <div className="flex flex-col gap-1">
                <h2 className="font-display text-[22px] font-extrabold leading-snug">{operator.name}</h2>
                <p className="text-ink-secondary">{t('summary', { count: operator.tourCount })}</p>
                {!!operator.onRequestCount && <p className="text-sm text-ink-secondary">{t('onRequestCount', { count: operator.onRequestCount })}</p>}
                {operator.lastCheckedAt && <p className="text-sm text-ink-muted">{t('checked', { date: shortDate(operator.lastCheckedAt, locale) })}</p>}
              </div>
            </div>
            {operator.googlePlaceId && process.env.GOOGLE_MAPS_BROWSER_KEY && (
              <GoogleRating apiKey={process.env.GOOGLE_MAPS_BROWSER_KEY} placeId={operator.googlePlaceId} name={operator.name} />
            )}
            <Link href={`/operators/${operator.slug}`} className="ts-btn ts-btn--secondary mt-auto">{t('viewTours')}</Link>
          </li>
        ))}
      </ul>
    </div>
  );
}
