import type { MetadataRoute } from 'next';
import { routing } from '@/i18n/routing';
import { alternates, SITE } from '@/lib/seo';
import { stories, storyLanguages } from '@/lib/stories';
import type { Destination, Operator, OnRequestTour } from '@/lib/api';
import type { components } from '@/lib/schema';

// Built on request: the API is not there while the website is being built.
export const dynamic = 'force-dynamic';

async function get<T>(path: string): Promise<T> {
  const response = await fetch(`${process.env.API_URL ?? 'http://127.0.0.1:8080'}/api/v1/public${path}`, { next: { revalidate: 3600 } });
  if (!response.ok) throw new Error(`API ${response.status} for ${path}`);
  return response.json() as Promise<T>;
}

export default async function sitemap(): Promise<MetadataRoute.Sitemap> {
  const [search, onRequest, destinations, operators] = await Promise.all([
    get<components['schemas']['SearchResult']>('/search'), get<OnRequestTour[]>('/on-request'),
    get<Destination[]>('/destinations'), get<Operator[]>('/operators'),
  ]);
  const paths = ['', '/search', '/destinations', '/operators', '/on-request', '/how-we-check', '/privacy', '/stories',
    ...destinations.map((d) => `/destinations/${d.slug}`), ...operators.map((o) => `/operators/${o.slug}`),
    ...[...search.items, ...onRequest].map((t) => `/tours/${t.slug}`)];
  const pages = [...new Set(paths)].flatMap((path) => ['en', 'bn'].map((locale) => ({
    url: `${SITE}/${locale}${path}`, alternates: { languages: alternates(locale, path)!.languages as Record<string, string> },
  })));
  // A story is listed only in the languages it is written in.
  const told = routing.locales.flatMap((locale) => stories(locale).map((s) => ({
    url: `${SITE}/${locale}/stories/${s.slug}`,
    lastModified: s.published,
    alternates: { languages: Object.fromEntries(storyLanguages(s.slug).map((l) => [l, `${SITE}/${l}/stories/${s.slug}`])) },
  })));
  return [...pages, ...told];
}
