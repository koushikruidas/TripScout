import type { Metadata } from 'next';
import { getTranslations, setRequestLocale } from 'next-intl/server';
import { notFound } from 'next/navigation';
import { Fragment } from 'react';
import { Picture } from '@/components/Picture';
import { TourCard } from '@/components/TourCard';
import { Link } from '@/i18n/navigation';
import { api } from '@/lib/api';
import { searchContext } from '@/lib/context';
import { longDate } from '@/lib/format';
import { SITE } from '@/lib/seo';
import { preview, story, storyLanguages } from '@/lib/stories';

export const dynamic = 'force-dynamic';

type Props = { params: Promise<{ locale: string; slug: string }> };

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const { locale, slug } = await params;
  const s = story(locale, slug);
  if (!s) return {};
  const url = (l: string) => `${SITE}/${l}/stories/${slug}`;
  const written = storyLanguages(slug);
  const image = preview(locale, s);
  return {
    title: s.seoTitle,
    description: s.description,
    ...(s.keywords.length ? { keywords: s.keywords } : {}),
    alternates: {
      canonical: url(locale),
      languages: { ...Object.fromEntries(written.map((l) => [l, url(l)])), 'x-default': url(written[0]) },
    },
    openGraph: { type: 'article', siteName: 'TripScout', locale: locale === 'bn' ? 'bn_IN' : 'en_IN', url: url(locale), publishedTime: s.published, images: [image] },
    twitter: { card: 'summary_large_image', images: [image] },
  };
}

/** **Bold** and *emphasis* inside a paragraph, list item or table cell. */
const inline = (text: string) => text.split(/(\*\*[^*]+\*\*|\*[^*]+\*)/).map((part, i) => {
  if (part.startsWith('**')) return <strong key={i}>{part.slice(2, -2)}</strong>;
  if (part.startsWith('*') && part.length > 2) return <em key={i}>{part.slice(1, -1)}</em>;
  return <Fragment key={i}>{part}</Fragment>;
});

export default async function StoryPage({ params }: Props) {
  const { locale, slug } = await params;
  setRequestLocale(locale);
  const s = story(locale, slug);
  if (!s) notFound();
  const t = await getTranslations('stories');

  // Links and tour cards only for places that have listings today; if the API is down the story still reads.
  const places = await api.destinations()
    .then((all) => s.destinations.flatMap((d) => all.find((x) => x.slug === d) ?? []))
    .catch(() => []);
  const results = await Promise.all(places.map((p) => api.search({ destination: p.slug, sort: 'DEPARTURE' }).then((r) => r.items).catch(() => [])));
  const tours = [...new Map(results.flat().map((tour) => [tour.slug, tour])).values()].slice(0, 3);

  const jsonLd = {
    '@context': 'https://schema.org', '@type': 'BlogPosting', headline: s.title, description: s.description, inLanguage: locale,
    datePublished: s.published, dateModified: s.published, wordCount: s.words, articleSection: 'Travel',
    ...(s.keywords.length ? { keywords: s.keywords.join(', ') } : {}),
    author: { '@type': 'Organization', name: 'TripScout', url: SITE }, image: `${SITE}${s.hero}`, mainEntityOfPage: `${SITE}/${locale}/stories/${slug}`,
    publisher: { '@type': 'Organization', name: 'TripScout', url: SITE },
  };
  const crumbs = {
    '@context': 'https://schema.org', '@type': 'BreadcrumbList',
    itemListElement: [
      { '@type': 'ListItem', position: 1, name: t('home'), item: `${SITE}/${locale}` },
      { '@type': 'ListItem', position: 2, name: t('title'), item: `${SITE}/${locale}/stories` },
      { '@type': 'ListItem', position: 3, name: s.title, item: `${SITE}/${locale}/stories/${slug}` },
    ],
  };

  return (
    <article className="wrap flex flex-col gap-8 pt-4">
      <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: JSON.stringify(jsonLd).replace(/</g, '\\u003c') }} />
      <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: JSON.stringify(crumbs).replace(/</g, '\\u003c') }} />
      <nav aria-label={t('breadcrumb')} className="flex flex-wrap items-center gap-x-2 text-sm text-ink-muted">
        <Link href="/" className="inline-flex min-h-target items-center underline">{t('home')}</Link>
        <span aria-hidden="true">/</span>
        <Link href="/stories" className="inline-flex min-h-target items-center underline">{t('title')}</Link>
      </nav>

      <Picture frame="mx-auto -mt-4 aspect-[4/3] w-full max-w-[960px] rounded-hero md:aspect-[16/9]" src={s.hero} alt={s.heroAlt} fill priority sizes="(max-width: 992px) 100vw, 960px" />

      <header className="mx-auto flex w-full max-w-[680px] flex-col gap-4">
        <h1 className="font-display text-[32px] font-extrabold leading-tight md:text-[48px]">{s.title}</h1>
        {s.blocks.map((b, i) => (b.kind === 'lead' ? <p key={i} className="text-xl leading-relaxed text-ink-secondary">{b.text}</p> : null))}
        <p className="border-b border-subtle pb-5 text-sm text-ink-muted">
          <time dateTime={s.published}>{longDate(s.published, locale)}</time> · {t('minutes', { count: s.minutes })}
        </p>
      </header>

      <div className={`mx-auto flex w-full max-w-[680px] flex-col gap-5 text-[17px] md:text-[19px] ${locale === 'bn' ? 'leading-[1.9]' : 'leading-[1.75]'}`}>
        {s.blocks.map((b, i) => {
          if (b.kind === 'lead') return null;
          if (b.kind === 'subheading') return <h3 key={i} className="mt-4 font-display text-[20px] font-bold leading-snug md:text-[24px]">{b.text}</h3>;
          if (b.kind === 'heading') return <h2 key={i} className="mt-8 font-display text-[24px] font-extrabold leading-snug md:text-[30px]">{b.text}</h2>;
          if (b.kind === 'image') return <Picture key={i} frame="my-3 aspect-[3/2] rounded-card" src={b.src} alt={b.alt} fill sizes="(max-width: 712px) 100vw, 680px" />;
          if (b.kind === 'list') return <ul key={i} className="flex list-disc flex-col gap-2 pl-6">{b.items.map((item, j) => <li key={j}>{inline(item)}</li>)}</ul>;
          if (b.kind === 'table') {
            return (
              <div key={i} className="my-2 overflow-x-auto rounded-card border border-subtle">
                <table className="w-full border-collapse text-base">
                  <thead className="bg-mist"><tr>{b.head.map((h, j) => <th key={j} scope="col" className={`px-4 py-3 font-bold ${b.right[j] ? 'text-right' : 'text-left'}`}>{h}</th>)}</tr></thead>
                  <tbody>{b.rows.map((row, r) => <tr key={r} className="border-t border-subtle">{row.map((c, j) => <td key={j} className={`px-4 py-3 ${b.right[j] ? 'whitespace-nowrap text-right' : ''}`}>{inline(c)}</td>)}</tr>)}</tbody>
                </table>
              </div>
            );
          }
          return <p key={i}>{inline(b.text)}</p>;
        })}
        <p className="mt-4 text-sm text-ink-muted">{t('imageNote')}</p>
      </div>

      <aside className="mx-auto flex w-full max-w-[680px] flex-col items-start gap-3 rounded-card bg-mist p-6">
        <p className="font-display text-xl font-bold">{t('ctaTitle')}</p>
        <Link href="/search" className="ts-btn ts-btn--primary" style={{ color: '#fff' }}>{t('ctaButton')}</Link>
        {places.length > 0 && (
          <div className="flex flex-wrap gap-2">
            {places.map((p) => (
              <Link key={p.slug} href={`/destinations/${p.slug}`} className="ts-btn ts-btn--secondary">{(locale === 'bn' && p.nameBn) || p.name}</Link>
            ))}
          </div>
        )}
      </aside>

      {tours.length > 0 && (
        <section className="mx-auto flex w-full max-w-[960px] flex-col gap-3">
          <h2 className="font-display text-[22px] font-extrabold md:text-3xl">{t('tours')}</h2>
          {tours.map((tour) => <TourCard key={tour.slug} tour={tour} context={searchContext({ from: 'destination', destination: places[0].slug })} />)}
        </section>
      )}
    </article>
  );
}
