import { useTranslations } from 'next-intl';
import { Link } from '@/i18n/navigation';

export type Scope = 'DOMESTIC' | 'INTERNATIONAL';
export const SCOPES = ['DOMESTIC', 'INTERNATIONAL'] as const;
export const toScope = (value?: string): Scope | undefined => SCOPES.find((s) => s === value);

/** Splits a list into the India part and the abroad part, leaving out an empty one. */
export const byScope = <T extends { international?: boolean }>(items: T[]) =>
  SCOPES.map((scope) => ({ scope, items: items.filter((i) => !!i.international === (scope === 'INTERNATIONAL')) })).filter((g) => g.items.length > 0);

/** All / Domestic / International, as links so the choice lives in the address. */
export function ScopeTabs({ current, href }: { current?: Scope; href: (scope?: Scope) => string }) {
  const t = useTranslations('scope');
  return (
    <nav aria-label={t('label')} className="flex flex-wrap gap-2">
      {[undefined, ...SCOPES].map((scope) => (
        <Link key={scope ?? 'ALL'} href={href(scope)} aria-current={current === scope ? 'page' : undefined}
          className={`ts-btn ${current === scope ? 'ts-btn--primary !text-white' : 'ts-btn--quiet'}`}>
          {t(scope ?? 'ALL')}
        </Link>
      ))}
    </nav>
  );
}
