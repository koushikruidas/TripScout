import { getTranslations, setRequestLocale } from 'next-intl/server';
import { Photo } from '@/components/ui';
import { Link } from '@/i18n/navigation';
import { api } from '@/lib/api';

export const dynamic = 'force-dynamic';

export default async function Destinations({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  setRequestLocale(locale);
  const [t, destinations] = await Promise.all([getTranslations('home'), api.destinations()]);
  return (
    <div className="wrap flex flex-col gap-6 pt-8">
      <h1 className="font-display text-[32px] font-extrabold md:text-[60px]">{t('destinationsTitle')}</h1>
      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4 lg:gap-6">
        {destinations.map((d) => (
          <Link key={d.slug} href={`/destinations/${d.slug}`} className="flex flex-col gap-2 !text-ink">
            <Photo places={[d.slug]} caption={(locale === 'bn' && d.nameBn) || d.name} className="aspect-[3/2] rounded-card" sizes="(max-width: 1024px) 50vw, 300px" />
            <span className="font-display text-xl font-semibold">{(locale === 'bn' && d.nameBn) || d.name}</span>
            <span className="text-sm text-ink-muted">{t('destinationCounts', { tours: d.tourCount, departures: d.departureCount })}</span>
          </Link>
        ))}
      </div>
    </div>
  );
}
