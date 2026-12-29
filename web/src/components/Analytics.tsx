import Script from 'next/script';
import { ConsentBanner } from '@/components/ConsentBanner';

// Google Analytics 4 and Microsoft Clarity. Each loads only when its ID is set in the environment, so deployments
// without the IDs send nothing, and the dev server never loads them. IDs are read at request time, not baked into the build.
//
// Consent (product owner's decision, 2026-12-09): both tools run for every visitor. Until a visitor accepts, and
// after they decline, they run without cookies (Google Consent Mode v2, Clarity's consent signal). Accepting turns
// the cookies on. The choice is kept in this browser only, under CONSENT_KEY, and can be changed from the footer.
const GA_ID = /^G-[A-Z0-9]+$/;
const CLARITY_ID = /^[a-z0-9]+$/i;
export const CONSENT_KEY = 'ts-consent'; // 'granted' | 'denied'; absent until the visitor chooses

// Runs before either tool starts: reads the saved choice and states it as the starting consent.
const READ_CONSENT = `var c='denied';try{if(localStorage.getItem('${CONSENT_KEY}')==='granted')c='granted';}catch(e){}`;

export function Analytics() {
  // The dev server (./run-local.sh) reads the real IDs from .env too; never let local previews count as visits.
  if (process.env.NODE_ENV !== 'production') return null;
  const ga = process.env.GA_MEASUREMENT_ID?.trim();
  const clarity = process.env.CLARITY_PROJECT_ID?.trim();
  const useGa = !!ga && GA_ID.test(ga);
  const useClarity = !!clarity && CLARITY_ID.test(clarity);
  if (!useGa && !useClarity) return null;
  return (
    <>
      {useGa && (
        <>
          <Script id="ga-init" strategy="afterInteractive">
            {`${READ_CONSENT}window.dataLayer=window.dataLayer||[];function gtag(){dataLayer.push(arguments);}window.gtag=gtag;gtag('consent','default',{analytics_storage:c,ad_storage:'denied',ad_user_data:'denied',ad_personalization:'denied'});gtag('js',new Date());gtag('config','${ga}');`}
          </Script>
          <Script src={`https://www.googletagmanager.com/gtag/js?id=${ga}`} strategy="afterInteractive" />
        </>
      )}
      {useClarity && (
        <Script id="clarity-init" strategy="afterInteractive">
          {`${READ_CONSENT}(function(c,l,a,r,i,t,y){c[a]=c[a]||function(){(c[a].q=c[a].q||[]).push(arguments)};t=l.createElement(r);t.async=1;t.src="https://www.clarity.ms/tag/"+i;y=l.getElementsByTagName(r)[0];y.parentNode.insertBefore(t,y);})(window,document,"clarity","script","${clarity}");window.clarity('consentv2',{ad_Storage:'denied',analytics_Storage:c});`}
        </Script>
      )}
      <ConsentBanner />
    </>
  );
}
