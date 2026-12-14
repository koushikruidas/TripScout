// Link-preview images (1200x630) for one story, one per language: node scripts/story-og.mjs <slug>
// Draws the story's hero photo, the wordmark and the headline in headless Chrome, so Bengali is shaped correctly.
// Needs macOS (sips) and Google Chrome. The headline is the title, split at its first ":".
import { execFileSync } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const web = path.join(path.dirname(fileURLToPath(import.meta.url)), '..');
const chrome = process.env.CHROME ?? '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const slug = process.argv[2];
if (!/^[a-z0-9-]+$/.test(slug ?? '')) throw new Error('usage: node scripts/story-og.mjs <slug>');
const images = path.join(web, 'public', 'stories', slug);
const work = mkdtempSync(path.join(tmpdir(), 'story-og-'));
const escape = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;');

for (const locale of ['en', 'bn']) {
  const source = path.join(web, 'content', 'stories', slug, `${locale}.md`);
  if (!existsSync(source)) continue;
  const header = readFileSync(source, 'utf8');
  const field = (name) => header.match(new RegExp(`^${name}: (.*)$`, 'm'))[1];
  const [head, ...rest] = field('title').split(': ');
  const font = locale === 'bn' ? "'Anek Bangla'" : "'Bricolage Grotesque'";
  const html = `<!doctype html><html lang="${locale}"><meta charset="utf-8">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Anek+Bangla:wght@500;700&family=Bricolage+Grotesque:wght@500;800&display=block">
<style>
  body { margin: 0; width: 1200px; height: 630px; overflow: hidden; position: relative; font-family: ${font}, sans-serif; color: #fff; }
  .hero { position: absolute; width: 1200px; height: 630px; object-fit: cover; }
  .shade { position: absolute; inset: 0; background: linear-gradient(transparent 30%, rgba(16,32,30,.88) 100%); }
  .mark { position: absolute; left: 56px; top: 44px; background: #fff; border-radius: 18px; padding: 12px 22px; }
  .mark img { display: block; height: 64px; }
  .words { position: absolute; left: 56px; right: 56px; bottom: 48px; }
  h1 { margin: 0; font-size: ${locale === 'bn' ? 66 : 60}px; line-height: ${locale === 'bn' ? 1.35 : 1.15}; font-weight: ${locale === 'bn' ? 700 : 800}; text-wrap: balance; }
  p { margin: 12px 0 0; font-size: 32px; font-weight: 500; line-height: 1.5; }
</style>
<img class="hero" src="${pathToFileURL(path.join(images, field('hero')))}">
<div class="shade"></div>
<div class="mark"><img src="${pathToFileURL(path.join(web, 'public', 'brand', 'wordmark.png'))}"></div>
<div class="words"><h1>${escape(head)}</h1>${rest.length ? `<p>${escape(rest.join(': '))}</p>` : ''}</div>`;
  const page = path.join(work, `${locale}.html`);
  const shot = path.join(work, `${locale}.png`);
  writeFileSync(page, html);
  execFileSync(chrome, ['--headless', '--disable-gpu', '--hide-scrollbars', '--force-device-scale-factor=1', '--window-size=1200,630',
    '--virtual-time-budget=10000', `--screenshot=${shot}`, pathToFileURL(page).href], { stdio: 'ignore', timeout: 60000 });
  const out = path.join(images, `og-${locale}.jpg`);
  execFileSync('sips', ['-s', 'format', 'jpeg', '-s', 'formatOptions', '82', shot, '--out', out], { stdio: 'ignore' });
  console.log(out);
}
rmSync(work, { recursive: true, force: true });
