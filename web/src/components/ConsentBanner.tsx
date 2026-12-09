'use client';

import { useTranslations } from 'next-intl';
import { useEffect, useState } from 'react';
import { Link } from '@/i18n/navigation';

const KEY = 'ts-consent'; // keep in step with CONSENT_KEY in Analytics.tsx (a server file, so it cannot be imported here)
export const OPEN_EVENT = 'ts:consent-open';

type Choice = 'granted' | 'denied';
type Tools = { gtag?: (...args: unknown[]) => void; clarity?: (...args: unknown[]) => void };

/** Tells both tools the visitor's choice. They are already running, without cookies, until it is 'granted'. */
function apply(choice: Choice) {
  const w = window as unknown as Tools;
  w.gtag?.('consent', 'update', { analytics_storage: choice });
  w.clarity?.('consentv2', { ad_Storage: 'denied', analytics_Storage: choice });
}

function stored(): Choice | null {
  try { const v = localStorage.getItem(KEY); return v === 'granted' || v === 'denied' ? v : null; } catch { return null; }
}

/** Asks once. The footer's "Cookie choices" button asks again. Rendered only when a tracking tool is configured. */
export function ConsentBanner() {
  const t = useTranslations('consent');
  const [open, setOpen] = useState(false);

  useEffect(() => {
    if (stored() === null) setOpen(true);
    const reopen = () => setOpen(true);
    window.addEventListener(OPEN_EVENT, reopen);
    return () => window.removeEventListener(OPEN_EVENT, reopen);
  }, []);

  if (!open) return null;
  const choose = (choice: Choice) => {
    try { localStorage.setItem(KEY, choice); } catch { /* private window: the choice lasts until the tab closes */ }
    apply(choice);
    setOpen(false);
  };
  return (
    <section role="region" aria-label={t('label')}
      className="fixed inset-x-3 bottom-[4.5rem] z-20 mx-auto flex max-w-3xl flex-col gap-3 rounded-lg border border-line bg-white p-4 shadow-lg md:bottom-4">
      <p className="text-sm text-ink-secondary">
        {t('text')} <Link href="/privacy" className="underline">{t('more')}</Link>
      </p>
      <div className="flex flex-wrap gap-3">
        <button type="button" onClick={() => choose('granted')} className="ts-btn ts-btn--primary">{t('accept')}</button>
        <button type="button" onClick={() => choose('denied')} className="ts-btn ts-btn--secondary">{t('decline')}</button>
      </div>
    </section>
  );
}
