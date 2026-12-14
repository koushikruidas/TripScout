import { getTranslations, setRequestLocale } from 'next-intl/server';
import { Picture } from '@/components/Picture';
import { Link } from '@/i18n/navigation';
import { shortDate } from '@/lib/format';
import { alternates } from '@/lib/seo';
import { stories } from '@/lib/stories';

export const dynamic = 'force-dynamic'; // a story with a future date appears on its day, without a new build

export async function generateMetadata({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  const t = await getTranslations({ locale, namespace: 'stories' });
  return { title: t('title'), description: t('lead'), alternates: alternates(locale, '/stories') };
}

export default async function StoriesPage({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  setRequestLocale(locale);
  const t = await getTranslations('stories');
  return (
    <div className="wrap flex flex-col gap-8 pt-8">
      <header className="flex max-w-2xl flex-col gap-2">
        <h1 className="font-display text-[32px] font-extrabold md:text-[44px]">{t('title')}</h1>
        <p className="text-ink-secondary">{t('lead')}</p>
      </header>
      <ul className="grid gap-8 md:grid-cols-2 lg:grid-cols-3">
        {stories(locale).map((s, i) => (
          <li key={s.slug}>
            <Link href={`/stories/${s.slug}`} className="flex flex-col gap-3 !text-ink">
              <Picture frame="aspect-[3/2] rounded-card" src={s.hero} alt={s.heroAlt} fill priority={i === 0} sizes="(max-width: 768px) 100vw, 400px" />
              <h2 className="font-display text-[22px] font-extrabold leading-snug">{s.title}</h2>
              <p className="text-sm text-ink-secondary">{s.description}</p>
              <p className="text-sm text-ink-muted">{shortDate(s.published, locale)} · {t('minutes', { count: s.minutes })}</p>
            </Link>
          </li>
        ))}
      </ul>
    </div>
  );
}
