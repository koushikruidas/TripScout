'use client';

import { useTranslations } from 'next-intl';

export default function Error({ reset }: { reset: () => void }) {
  const t = useTranslations('common');
  return (
    <div className="wrap flex flex-col items-start gap-4 py-section-sm">
      <p>{t('error')}</p>
      <button className="ts-btn ts-btn--secondary" onClick={reset}>{t('retry')}</button>
    </div>
  );
}
