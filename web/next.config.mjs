import { readFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import createNextIntlPlugin from 'next-intl/plugin';

const here = path.dirname(fileURLToPath(import.meta.url));

// The browser key for Google's rating component lives in the repository's .env with the other keys. Only this one
// variable is read here; a real environment variable wins.
try {
  const line = readFileSync(path.join(here, '..', '.env'), 'utf8').match(/^GOOGLE_MAPS_BROWSER_KEY=(.*)$/m);
  if (line) process.env.GOOGLE_MAPS_BROWSER_KEY ||= line[1].trim();
} catch {
  // no .env: operator pages simply have no Google block
}

/** The root is the repository so that design/tokens can be imported directly (one source of truth). */
export default createNextIntlPlugin('./src/i18n/request.ts')({
  agentRules: false,
  devIndicators: false,
  output: 'standalone',                              // small production image (web/Dockerfile)
  outputFileTracingRoot: path.join(here, '..'),
  turbopack: { root: path.join(here, '..') },
});
