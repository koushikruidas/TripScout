'use client';

import Image from 'next/image';
import { useLocale, useTranslations } from 'next-intl';
import { Link, usePathname } from '@/i18n/navigation';

/** The product owner's wordmark (docs/decisions.md); replaces the mark in design/DESIGN.md §4.9. */
function Logo() {
  return (
    <Link href="/" className="flex min-h-target items-center">
      <Image src="/brand/wordmark.png" alt="TripScout" width={567} height={160} priority className="h-11 w-auto md:h-14" />
    </Link>
  );
}

const NAV = [['findTours', '/search'], ['destinations', '/destinations'], ['operators', '/operators'], ['leavingSoon', '/search?sort=DEPARTURE'], ['onRequest', '/on-request'], ['howWeCheck', '/how-we-check']] as const;

export function Header() {
  const t = useTranslations('nav');
  const locale = useLocale();
  const pathname = usePathname();
  return (
    <header className="border-b border-subtle">
      <div className="wrap flex flex-wrap items-center justify-between gap-x-6 gap-y-2 py-3">
        <Logo />
        <nav className="hidden gap-7 text-[15px] font-medium md:flex">
          {NAV.map(([key, href]) => <Link key={key} href={href} className="flex min-h-target items-center !text-ink">{t(key)}</Link>)}
        </nav>
        <div className="flex rounded-full bg-mist p-1">
          {(['en', 'bn'] as const).map((l) => (
            <Link key={l} href={pathname} locale={l} lang={l} aria-current={l === locale}
              className={`flex min-h-[40px] items-center rounded-full px-4 text-sm font-semibold ${l === locale ? 'bg-white !text-ink shadow-sm' : '!text-ink-secondary'}`}>
              {l === 'en' ? 'EN' : 'বাংলা'}
            </Link>
          ))}
        </div>
      </div>
    </header>
  );
}

export function Footer() {
  const t = useTranslations('footer');
  return (
    <footer className="mt-section-sm bg-mist pb-24 pt-10 md:mt-section md:pb-10">
      <div className="wrap flex flex-col gap-3 text-sm text-ink-secondary">
        <p className="max-w-3xl">{t('trust')}</p>
        <p className="text-ink-muted">{t('seatNote')}</p>
      </div>
    </footer>
  );
}

export function TabBar() {
  const t = useTranslations('nav');
  const pathname = usePathname();
  if (pathname.startsWith('/tours/')) return null; // the tour page has its own contact bar
  return (
    <nav className="fixed inset-x-0 bottom-0 z-10 flex border-t border-line bg-white md:hidden">
      {([['discover', '/'], ['search', '/search'], ['destinations', '/destinations'], ['operators', '/operators']] as const).map(([key, href]) => (
        <Link key={key} href={href} aria-current={pathname === href}
          className={`flex min-h-target-lg flex-1 items-center justify-center text-sm font-semibold ${pathname === href ? '!text-brand' : '!text-ink-muted'}`}>
          {t(key)}
        </Link>
      ))}
    </nav>
  );
}
