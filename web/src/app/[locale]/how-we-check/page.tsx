import { getTranslations, setRequestLocale } from 'next-intl/server';

export default async function HowWeCheck({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  setRequestLocale(locale);
  const t = await getTranslations('how');
  return (
    <div className="wrap flex max-w-3xl flex-col gap-6 pt-8">
      <h1 className="font-display text-[32px] font-extrabold md:text-[44px]">{t('title')}</h1>
      {(['p1', 'p2', 'p3', 'p4'] as const).map((k) => <p key={k} className="text-ink-secondary">{t(k)}</p>)}
    </div>
  );
}
