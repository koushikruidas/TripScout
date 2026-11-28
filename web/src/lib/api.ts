import 'server-only';
import { getLocale } from 'next-intl/server';
import { notFound } from 'next/navigation';
import type { components } from './schema';

type S = components['schemas'];
export type SearchItem = S['SearchItem'];
export type PackageDetail = S['PackageDetail'];
export type Fare = S['Fare'];
export type Departure = S['Departure'];
export type Destination = S['Destination'];
export type Operator = S['Operator'];
export type Contact = S['Contact'];
export type OnRequestTour = S['OnRequestTour'];

const BASE = process.env.API_URL ?? 'http://127.0.0.1:8080';

async function get<T>(path: string, params: Record<string, string | undefined> = {}): Promise<T> {
  const url = new URL(`${BASE}/api/v1/public${path}`);
  url.searchParams.set('locale', await getLocale()); // content comes back in the page's language
  for (const [key, value] of Object.entries(params)) if (value) url.searchParams.set(key, value);
  const response = await fetch(url, { next: { revalidate: 30 } });
  if (response.status === 404) notFound();
  if (!response.ok) throw new Error(`API ${response.status} for ${url.pathname}`);
  return response.json() as Promise<T>;
}

export const api = {
  search: (params: Record<string, string | undefined> = {}) => get<S['SearchResult']>('/search', params),
  tour: (slug: string) => get<PackageDetail>(`/packages/${encodeURIComponent(slug)}`),
  destinations: () => get<Destination[]>('/destinations'),
  operators: () => get<Operator[]>('/operators'),
  onRequest: (operator?: string) => get<OnRequestTour[]>('/on-request', { operator }),
};
