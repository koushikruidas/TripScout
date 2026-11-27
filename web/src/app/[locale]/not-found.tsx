import { useTranslations } from 'next-intl';
import { Link } from '@/i18n/navigation';

export default function NotFound() {
  const t = useTranslations('common');
  return (
    <div className="wrap flex flex-col items-start gap-4 py-section-sm">
      <h1 className="font-display text-3xl font-extrabold">{t('notFound')}</h1>
      <Link href="/search" className="ts-btn ts-btn--secondary">{t('browse')}</Link>
    </div>
  );
}
