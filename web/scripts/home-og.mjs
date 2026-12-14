// The home page's link-preview images, public/og.jpg and og-bn.jpg (1200x630): node scripts/home-og.mjs
// Some chats (WhatsApp) show only the middle 630x630 square, so the wordmark and words stay inside it.
// The scene (scripts/og-home-scene.jpg) has no lettering of its own. Needs macOS (sips) and Google Chrome.
import { execFileSync } from 'node:child_process';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const web = path.join(path.dirname(fileURLToPath(import.meta.url)), '..');
const chrome = process.env.CHROME ?? '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const work = mkdtempSync(path.join(tmpdir(), 'home-og-'));

const WORDS = {
  en: { out: 'og.jpg', head: 'Compare group tours from many operators, in one place.', kicker: 'Group tours across India and abroad', font: "'Bricolage Grotesque'", size: 46, leading: 1.1, weight: 800 },
  bn: { out: 'og-bn.jpg', head: 'বেড়ানোর আগে, হিসেবটা মিলিয়ে নিন', kicker: 'বিভিন্ন অপারেটরের গ্রুপ ট্যুর, পাশাপাশি', font: "'Anek Bangla'", size: 66, leading: 1.28, weight: 700 },
};

for (const [locale, w] of Object.entries(WORDS)) {
  const html = `<!doctype html><html lang="${locale}"><meta charset="utf-8">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Anek+Bangla:wght@600;700&family=Bricolage+Grotesque:wght@600;800&display=block">
<style>
  body { margin: 0; width: 1200px; height: 630px; overflow: hidden; position: relative; font-family: ${w.font}, sans-serif; color: #10201E; }
  .scene { position: absolute; width: 1200px; height: 630px; object-fit: cover; object-position: bottom; }
  .wash { position: absolute; inset: 0; background: radial-gradient(ellipse 560px 330px at 50% 25%, rgba(255,255,255,.88), rgba(255,255,255,.55) 65%, rgba(255,255,255,0)); }
  .safe { position: absolute; left: 300px; top: 30px; width: 600px; display: flex; flex-direction: column; align-items: center; text-align: center; }
  .safe img { display: block; height: 90px; margin-bottom: 18px; }
  h1 { margin: 0; font-size: ${w.size}px; line-height: ${w.leading}; font-weight: ${w.weight}; text-wrap: balance; }
  p { margin: 10px 0 0; font-size: 28px; font-weight: 600; line-height: 1.5; color: #8A5200; }
</style>
<img class="scene" src="${pathToFileURL(path.join(web, 'scripts', 'og-home-scene.jpg'))}">
<div class="wash"></div>
<div class="safe"><img src="${pathToFileURL(path.join(web, 'public', 'brand', 'wordmark.png'))}">
<h1>${w.head}</h1><p>${w.kicker}</p></div>`;
  const page = path.join(work, `${locale}.html`);
  const shot = path.join(work, `${locale}.png`);
  writeFileSync(page, html);
  execFileSync(chrome, ['--headless', '--disable-gpu', '--hide-scrollbars', '--force-device-scale-factor=1', '--window-size=1200,630',
    '--virtual-time-budget=10000', `--screenshot=${shot}`, pathToFileURL(page).href], { stdio: 'ignore', timeout: 60000 });
  const out = path.join(web, 'public', w.out);
  execFileSync('sips', ['-s', 'format', 'jpeg', '-s', 'formatOptions', '82', shot, '--out', out], { stdio: 'ignore' });
  console.log(out);
}
rmSync(work, { recursive: true, force: true });
