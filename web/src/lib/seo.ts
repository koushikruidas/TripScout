import type { Metadata } from 'next';

export const SITE = 'https://tripscout.co.in';

/** Whether search engines may list the site. On by product owner's decision, 2026-12-08 (docs/decisions.md). */
export const INDEXABLE = true;

/** This page's own address and its English and Bengali versions, without filters or the chosen date. */
export function alternates(locale: string, path = ''): Metadata['alternates'] {
  return { canonical: `${SITE}/${locale}${path}`, languages: { en: `${SITE}/en${path}`, bn: `${SITE}/bn${path}`, 'x-default': `${SITE}/en${path}` } };
}
