import { alternates } from '@/lib/seo';
import { getTranslations, setRequestLocale } from 'next-intl/server';

export async function generateMetadata({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  const t = await getTranslations({ locale, namespace: 'privacy' });
  return { title: t('title'), alternates: alternates(locale, '/privacy') };
}

export default async function Privacy({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  setRequestLocale(locale);
  const t = await getTranslations('privacy');
  const sections = t.raw('sections') as { h: string; p: string }[];
  return (
    <div className="wrap flex max-w-3xl flex-col gap-6 pt-8">
      <h1 className="font-display text-[32px] font-extrabold md:text-[44px]">{t('title')}</h1>
      <p className="text-sm text-ink-muted">{t('updated')}</p>
      {sections.map((s) => (
        <section key={s.h} className="flex flex-col gap-2">
          <h2 className="font-display text-xl font-bold">{s.h}</h2>
          <p className="text-ink-secondary">{s.p}</p>
        </section>
      ))}
    </div>
  );
}
