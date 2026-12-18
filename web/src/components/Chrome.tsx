'use client';

import Image from 'next/image';
import { useLocale, useTranslations } from 'next-intl';
import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { OPEN_EVENT } from '@/components/ConsentBanner';
import { Link, usePathname } from '@/i18n/navigation';

/** The product owner's wordmark (docs/decisions.md); replaces the mark in design/DESIGN.md §4.9. */
function Logo() {
  return (
    <Link href="/" className="flex min-h-target items-center">
      <Image src="/brand/wordmark.png" alt="TripScout" width={567} height={160} priority className="h-11 w-auto md:h-14" />
    </Link>
  );
}

const NAV = [['findTours', '/search'], ['destinations', '/destinations'], ['operators', '/operators'], ['stories', '/stories'], ['leavingSoon', '/search?sort=DEPARTURE'], ['howWeCheck', '/how-we-check']] as const;

const SLIDE_MS = 240; // the design tokens' base duration
// Changing language can rebuild the header before the pill arrives, so the slide in progress is kept outside it.
let slide: { from: string; to: string; at: number } | null = null;
const at = (l: string) => `translateX(${l === 'bn' ? 100 : 0}%)`;

function LanguageSwitch() {
  const locale = useLocale();
  const pathname = usePathname();
  const thumb = useRef<HTMLSpanElement>(null);
  const [chosen, setChosen] = useState(locale); // moves on tap, before the new page arrives
  useEffect(() => setChosen(locale), [locale]);

  useLayoutEffect(() => {
    if (!slide || slide.to !== locale || !thumb.current) return;
    const elapsed = performance.now() - slide.at;
    if (elapsed < SLIDE_MS && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      const rest = thumb.current.animate([{ transform: at(slide.from) }, { transform: at(slide.to) }], { duration: SLIDE_MS, easing: 'cubic-bezier(.2,.7,.2,1)' });
      rest.currentTime = elapsed; // carry on from where the old header had got to
    }
    slide = null;
  }, [locale]);

  return (
    <div className="relative grid grid-flow-col auto-cols-fr rounded-full bg-mist p-1">
      <span ref={thumb} aria-hidden style={{ transform: at(chosen), transitionTimingFunction: 'var(--ts-ease)' }}
        className="absolute inset-y-1 left-1 w-[calc(50%-4px)] rounded-full bg-white shadow-sm transition-transform duration-base motion-reduce:transition-none" />
      {(['en', 'bn'] as const).map((l) => (
        <Link key={l} href={pathname} locale={l} lang={l} aria-current={l === locale}
          onClick={(e) => {
            if (l === locale || e.metaKey || e.ctrlKey || e.shiftKey) return; // opening in a new tab leaves this one alone
            slide = { from: locale, to: l, at: performance.now() };
            setChosen(l);
          }}
          className={`relative flex min-h-[40px] items-center justify-center whitespace-nowrap rounded-full px-4 text-sm font-semibold transition-colors duration-base motion-reduce:transition-none ${l === chosen ? '!text-ink' : '!text-ink-secondary'}`}>
          {l === 'en' ? 'EN' : 'বাংলা'}
        </Link>
      ))}
    </div>
  );
}

export function Header() {
  const t = useTranslations('nav');
  return (
    <header className="border-b border-subtle">
      <div className="wrap flex flex-wrap items-center justify-between gap-x-6 gap-y-2 py-3">
        <Logo />
        <nav className="hidden gap-7 text-[15px] font-medium md:flex">
          {NAV.map(([key, href]) => <Link key={key} href={href} className="flex min-h-target items-center !text-ink">{t(key)}</Link>)}
        </nav>
        <LanguageSwitch />
      </div>
    </header>
  );
}

export function Footer() {
  const t = useTranslations('footer');
  const nav = useTranslations('nav');
  return (
    <footer className="mt-section-sm bg-mist pb-24 pt-10 md:mt-section md:pb-10">
      <div className="wrap flex flex-col gap-3 text-sm text-ink-secondary">
        <p className="max-w-3xl">{t('trust')}</p>
        <p className="text-ink-muted">{t('seatNote')}</p>
        <p className="flex flex-wrap gap-x-5">
          <Link href="/stories" className="inline-flex min-h-target items-center underline">{nav('stories')}</Link>
          <Link href="/privacy" className="inline-flex min-h-target items-center underline">{t('privacy')}</Link>
          <button type="button" onClick={() => window.dispatchEvent(new Event(OPEN_EVENT))} className="inline-flex min-h-target items-center underline">{t('cookies')}</button>
        </p>
      </div>
    </footer>
  );
}

export function TabBar() {
  const t = useTranslations('nav');
  const pathname = usePathname();
  if (pathname.startsWith('/tours/')) return null; // the tour page has its own contact bar
  const on = (href: string) => pathname === href || (href !== '/' && pathname.startsWith(`${href}/`)); // a story keeps its tab lit
  return (
    <nav className="fixed inset-x-0 bottom-0 z-10 flex border-t border-line bg-white md:hidden">
      {([['discover', '/'], ['search', '/search'], ['destinations', '/destinations'], ['operators', '/operators'], ['stories', '/stories']] as const).map(([key, href]) => (
        <Link key={key} href={href} aria-current={on(href)}
          className={`flex min-h-target-lg flex-auto items-center justify-center whitespace-nowrap px-1.5 text-[13px] font-semibold max-[340px]:px-1 max-[340px]:text-[11px] min-[400px]:text-sm ${on(href) ? '!text-brand' : '!text-ink-muted'}`}>
          {t(key)}
        </Link>
      ))}
    </nav>
  );
}
