import path from 'node:path';
import { fileURLToPath } from 'node:url';
import createNextIntlPlugin from 'next-intl/plugin';

const here = path.dirname(fileURLToPath(import.meta.url));

/** The root is the repository so that design/tokens can be imported directly (one source of truth). */
export default createNextIntlPlugin('./src/i18n/request.ts')({
  agentRules: false,
  devIndicators: false,
  turbopack: { root: path.join(here, '..') },
});
