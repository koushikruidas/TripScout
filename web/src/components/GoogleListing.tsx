'use client';

import { useLocale, useTranslations } from 'next-intl';
import { useEffect, useRef, useState } from 'react';

/* eslint-disable @typescript-eslint/no-explicit-any */
let places: Promise<void> | undefined;

/** Loads Google's script once per page load. The language is fixed by the first load. */
function loadPlaces(key: string, language: string) {
  places ??= new Promise<void>((resolve, reject) => {
    const w = window as any;
    w.tripscoutMapsReady = () => w.google.maps.importLibrary('places').then(() => resolve(), reject);
    const script = document.createElement('script');
    script.src = `https://maps.googleapis.com/maps/api/js?${new URLSearchParams({ key, language, region: 'IN', v: 'weekly', loading: 'async', callback: 'tripscoutMapsReady' })}`;
    script.async = true;
    script.onerror = () => reject(new Error('Google script not loaded'));
    document.head.appendChild(script);
  });
  return places;
}

/**
 * Puts Google's own component into `box`. It draws everything itself in the visitor's browser: we never receive or
 * store what it shows (Google's terms). Each one loaded is a billed request, so it can wait until it is on screen.
 */
function useGoogleComponent(apiKey: string, placeId: string, parts: string[], whenVisible: boolean) {
  const locale = useLocale();
  const box = useRef<HTMLDivElement>(null);
  const [failed, setFailed] = useState(false);
  const wanted = parts.join(' ');

  useEffect(() => {
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout> | undefined;
    const host = box.current!;
    setFailed(false);
    const fail = () => { if (!cancelled) { setFailed(true); host.replaceChildren(); } };
    const load = () => {
      timer = setTimeout(fail, 20000);
      (window as any).gm_authFailure = fail; // a wrong or wrongly restricted key
      loadPlaces(apiKey, locale).then(() => {
        if (cancelled) return;
        const details = document.createElement('gmp-place-details-compact');
        details.setAttribute('orientation', 'horizontal');
        const request = document.createElement('gmp-place-details-place-request');
        request.setAttribute('place', placeId);
        details.append(request, ...wanted.split(' ').map((tag) => document.createElement(tag)));
        details.addEventListener('gmp-load', () => clearTimeout(timer));
        details.addEventListener('gmp-error', fail);
        details.addEventListener('gmp-requesterror', fail);
        host.replaceChildren(details);
      }, fail);
    };
    let observer: IntersectionObserver | undefined;
    if (whenVisible) {
      observer = new IntersectionObserver((entries) => {
        if (entries.some((e) => e.isIntersecting)) { observer!.disconnect(); load(); }
      });
      observer.observe(host);
    } else load();
    return () => { cancelled = true; observer?.disconnect(); clearTimeout(timer); host.replaceChildren(); };
  }, [apiKey, placeId, locale, wanted, whenVisible]);

  return { box, failed };
}

const mapsLink = (name: string, placeId: string) =>
  `https://www.google.com/maps/search/?${new URLSearchParams({ api: '1', query: name, query_place_id: placeId })}`;

/** Rating and number of ratings only, for the operator list. */
export function GoogleRating({ apiKey, placeId, name }: { apiKey: string; placeId: string; name: string }) {
  const t = useTranslations('operator');
  const { box, failed } = useGoogleComponent(apiKey, placeId, ['gmp-place-rating', 'gmp-place-attribution'], true);
  return (
    <div className="google-rating rounded-control bg-mist px-1">
      <div ref={box} className={failed ? 'hidden' : 'min-h-[116px] min-w-0'} />
      {failed && <a className="flex min-h-target items-center px-3 text-sm font-semibold !text-brand underline underline-offset-4" href={mapsLink(name, placeId)} target="_blank" rel="noopener noreferrer nofollow">{t('googleRatingLink')}</a>}
    </div>
  );
}

/** Rating and office address on the operator page. The Google Maps link works even if the component can't load. */
export function GoogleListing({ apiKey, placeId, name }: { apiKey: string; placeId: string; name: string }) {
  const t = useTranslations('operator');
  const { box, failed } = useGoogleComponent(apiKey, placeId,
    ['gmp-place-name', 'gmp-place-rating', 'gmp-place-address', 'gmp-place-attribution'], false);
  const listing = mapsLink(name, placeId);
  return (
    <section className="google-listing ts-panel grid items-center gap-4 border border-line p-4 md:grid-cols-[1fr_minmax(0,500px)] md:p-6">
      <div className="flex flex-col items-start gap-2">
        <h2 className="font-display text-[22px] font-extrabold leading-snug">{t('googleTitle')}</h2>
        <p className="text-sm text-ink-secondary">{t('googleNote')}</p>
        <a className="flex min-h-target items-center gap-1 text-sm font-semibold !text-brand underline underline-offset-4" href={listing} target="_blank" rel="noopener noreferrer nofollow">
          {t('googleLink')} <span aria-hidden="true">↗</span>
        </a>
      </div>
      {/* Reserved height, so the page doesn't jump when Google's component arrives. */}
      <div ref={box} className={failed ? 'hidden' : 'min-h-[126px] min-w-0 overflow-hidden rounded-photo bg-page'} />
    </section>
  );
}
