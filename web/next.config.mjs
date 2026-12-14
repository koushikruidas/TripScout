import { readFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import createNextIntlPlugin from 'next-intl/plugin';

const here = path.dirname(fileURLToPath(import.meta.url));

// Browser keys and tracking IDs live in the repository's .env with the other keys. Only these variables are read
// here; a real environment variable wins.
try {
  const env = readFileSync(path.join(here, '..', '.env'), 'utf8');
  for (const name of ['GOOGLE_MAPS_BROWSER_KEY', 'GA_MEASUREMENT_ID', 'CLARITY_PROJECT_ID']) {
    const line = env.match(new RegExp(`^${name}=(.*)$`, 'm'));
    if (line) process.env[name] ||= line[1].trim();
  }
} catch {
  // no .env: operator pages have no Google block, and no analytics load
}

/** The root is the repository so that design/tokens can be imported directly (one source of truth). */
export default createNextIntlPlugin('./src/i18n/request.ts')({
  agentRules: false,
  devIndicators: false,
  output: 'standalone',                              // small production image (web/Dockerfile)
  outputFileTracingRoot: path.join(here, '..'),
  outputFileTracingIncludes: { '/*': ['./content/**/*'] }, // stories are read from disk when a page is asked for
  turbopack: { root: path.join(here, '..') },
});
