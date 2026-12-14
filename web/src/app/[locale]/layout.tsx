import { INDEXABLE } from '@/lib/seo';
import type { Metadata, Viewport } from 'next';
import { hasLocale, NextIntlClientProvider } from 'next-intl';
import { getTranslations, setRequestLocale } from 'next-intl/server';
import { notFound } from 'next/navigation';
import { Footer, Header, TabBar } from '@/components/Chrome';
import { Analytics } from '@/components/Analytics';
import { routing } from '@/i18n/routing';
import '../../../../design/tokens/tokens.css';
import '../globals.css';

export const viewport: Viewport = { width: 'device-width', initialScale: 1 };

export async function generateMetadata({ params }: { params: Promise<{ locale: string }> }): Promise<Metadata> {
  const { locale } = await params;
  const t = await getTranslations({ locale, namespace: 'home' });
  // Link previews (WhatsApp, Facebook, X). Titles and descriptions are left out so that each page's own are used.
  // The image has words on it, so each language has its own.
  const image = { width: 1200, height: 630, ...(locale === 'bn'
    ? { url: '/og-bn.jpg?v=2', alt: 'TripScout: বেড়ানোর আগে, হিসেবটা মিলিয়ে নিন' }
    : { url: '/og.jpg?v=2', alt: 'TripScout: compare group tours from many operators, in one place' }) };
  return {
    metadataBase: new URL('https://tripscout.co.in'),
    title: { default: `TripScout · ${t('title')}`, template: '%s · TripScout' },
    description: t('lead'),
    openGraph: { type: 'website', siteName: 'TripScout', locale: locale === 'bn' ? 'bn_IN' : 'en_IN', images: [image] },
    twitter: { card: 'summary_large_image', images: [image] },
    robots: { index: INDEXABLE },
    // Google Search Console ownership (2026-12-09). Public by design; removing it un-verifies the property.
    verification: { google: 'oFPZMr8MGDiinzjcPnEFEBtF_DPIr3SCOUZjZ_d-TC4' },
  };
}

export default async function LocaleLayout({ children, params }: { children: React.ReactNode; params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  if (!hasLocale(routing.locales, locale)) notFound();
  setRequestLocale(locale);
  return (
    <html lang={locale}>
      <head>
        {/* The @import in design/tokens/tokens.css does not survive bundling, so the same fonts are linked here. */}
        <link rel="preconnect" href="https://fonts.gstatic.com" crossOrigin="anonymous" />
        <link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Anek+Bangla:wght@400;500;600;700;800&family=Hind+Siliguri:wght@400;500;600;700&family=Bricolage+Grotesque:opsz,wght@12..96,400;12..96,600;12..96,800&family=IBM+Plex+Mono:wght@400;500;600&family=Inter:wght@400;500;600;700&display=swap" />
        {/* Bengali digits only: Hind Siliguri draws ১ as a small slanted stroke that is hard to read. */}
        <link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Noto+Sans+Bengali:wght@400;500;600;700&text=%E0%A7%A6%E0%A7%A7%E0%A7%A8%E0%A7%A9%E0%A7%AA%E0%A7%AB%E0%A7%AC%E0%A7%AD%E0%A7%AE%E0%A7%AF&display=swap" />
      </head>
      <body>
        <NextIntlClientProvider>
          <Header />
          <main>{children}</main>
          <Footer />
          <TabBar />
          <Analytics />
        </NextIntlClientProvider>
      </body>
    </html>
  );
}
