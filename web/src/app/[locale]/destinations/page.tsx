import { alternates } from '@/lib/seo';
import { getTranslations, setRequestLocale } from 'next-intl/server';
import { byScope } from '@/components/Scope';
import { Photo } from '@/components/ui';
import { Link } from '@/i18n/navigation';
import { api } from '@/lib/api';

export const dynamic = 'force-dynamic';

export async function generateMetadata({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  const t = await getTranslations({ locale, namespace: 'home' });
  return { title: t('destinationsTitle'), alternates: alternates(locale, '/destinations') };
}

export default async function Destinations({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  setRequestLocale(locale);
  const [t, ts, destinations] = await Promise.all([getTranslations('home'), getTranslations('scope'), api.destinations()]);
  const groups = byScope(destinations);
  return (
    <div className="wrap flex flex-col gap-6 pt-8">
      <h1 className="font-display text-[32px] font-extrabold md:text-[60px]">{t('destinationsTitle')}</h1>
      <nav aria-label={ts('label')} className="flex flex-wrap gap-2">
        {groups.map(({ scope }) => <a key={scope} href={`#${scope.toLowerCase()}`} className="ts-btn ts-btn--quiet">{ts(scope)}</a>)}
      </nav>
      {groups.map(({ scope, items }) => (
        <section key={scope} id={scope.toLowerCase()} className="flex scroll-mt-4 flex-col gap-4">
          <h2 className="font-display text-[22px] font-extrabold md:text-3xl">{ts(`heading_${scope}`)}</h2>
        <div className="grid grid-cols-2 gap-4 lg:grid-cols-4 lg:gap-6">
          {items.map((d) => (
            <Link key={d.slug} href={`/destinations/${d.slug}`} className="flex flex-col gap-2 !text-ink">
              <Photo places={[d.slug]} caption={(locale === 'bn' && d.nameBn) || d.name} className="aspect-[3/2] rounded-card" sizes="(max-width: 1024px) 50vw, 300px" />
              <span className="font-display text-xl font-semibold">{(locale === 'bn' && d.nameBn) || d.name}</span>
              <span className="text-sm text-ink-muted">{t('destinationCounts', { tours: d.tourCount, departures: d.departureCount })}</span>
            </Link>
          ))}
        </div>
        </section>
      ))}
    </div>
  );
}
