import { alternates } from '@/lib/seo';
import { getTranslations, setRequestLocale } from 'next-intl/server';
import { OnRequestCard } from '@/components/OnRequestCard';
import { byScope } from '@/components/Scope';
import { api } from '@/lib/api';

export const dynamic = 'force-dynamic';

export async function generateMetadata({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  const t = await getTranslations({ locale, namespace: 'onRequest' });
  return { title: t('title'), alternates: alternates(locale, '/on-request') };
}

export default async function OnRequestPage({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  setRequestLocale(locale);
  const [t, ts, tours] = await Promise.all([getTranslations('onRequest'), getTranslations('scope'), api.onRequest()]);
  return (
    <div className="wrap flex flex-col gap-4 pt-8">
      <header className="flex flex-col gap-2">
        <h1 className="font-display text-[32px] font-extrabold leading-tight md:text-[52px]">{t('title')}</h1>
        <p className="text-ink-secondary">{t('lead')}</p>
      </header>
      {tours.length === 0 && <p className="text-ink-muted">{t('none')}</p>}
      {byScope(tours).map(({ scope, items }) => (
        <section key={scope} className="flex flex-col gap-4">
          <h2 className="font-display text-[22px] font-extrabold md:text-3xl">{ts(`heading_${scope}`)}</h2>
          {items.map((tour) => <OnRequestCard key={tour.slug} tour={tour} context="from=on-request" />)}
        </section>
      ))}
    </div>
  );
}
