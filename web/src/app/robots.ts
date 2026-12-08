import type { MetadataRoute } from 'next';
import { INDEXABLE, SITE } from '@/lib/seo';

// Crawling stays allowed even if indexing is switched off, so that crawlers can read each page's "noindex".
export default function robots(): MetadataRoute.Robots {
  return { rules: { userAgent: '*', allow: '/' }, sitemap: INDEXABLE ? `${SITE}/sitemap.xml` : undefined };
}
