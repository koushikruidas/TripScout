import 'server-only';
import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import path from 'node:path';
import { routing } from '@/i18n/routing';

/**
 * Stories are files: content/stories/<slug>/<locale>.md, photos in public/stories/<slug>/. Each language is written
 * separately. The markdown used is only what stories need: paragraphs, "## " and "### " headings, *emphasis*, **bold**,
 * "- " bullet lists, pipe tables, and "![alt](file.jpg)" on its own line. A future `published` date keeps a story hidden until that day (IST).
 */
export type Block =
  | { kind: 'heading' | 'subheading' | 'text' | 'lead'; text: string }
  | { kind: 'image'; src: string; alt: string }
  | { kind: 'list'; items: string[] }
  | { kind: 'table'; head: string[]; rows: string[][]; right: boolean[] };
export type Story = {
  slug: string; title: string; seoTitle: string; description: string; published: string; destinations: string[];
  hero: string; heroAlt: string; keywords: string[]; blocks: Block[]; minutes: number; words: number;
};

const ROOT = path.join(process.cwd(), 'content', 'stories');

function parse(slug: string, source: string): Story {
  const [, head, body] = source.match(/^---\n([\s\S]*?)\n---\n([\s\S]*)$/) ?? [];
  if (!head) throw new Error(`story ${slug}: missing header`);
  const meta = Object.fromEntries(head.split('\n').map((line) => {
    const colon = line.indexOf(':');
    return [line.slice(0, colon).trim(), line.slice(colon + 1).trim()];
  }));
  for (const key of ['title', 'seoTitle', 'description', 'published', 'hero', 'heroAlt']) if (!meta[key]) throw new Error(`story ${slug}: missing ${key}`);
  const file = (name: string) => `/stories/${slug}/${name}`;
  const blocks = body.split(/\n{2,}/).map((b) => b.trim()).filter(Boolean).map((b): Block => {
    const image = b.match(/^!\[(.*)\]\((.+)\)$/);
    if (image) return { kind: 'image', alt: image[1], src: file(image[2]) };
    if (b.startsWith('### ')) return { kind: 'subheading', text: b.slice(4) };
    if (b.startsWith('## ')) return { kind: 'heading', text: b.slice(3) };
    const lines = b.split('\n');
    if (lines.every((l) => l.startsWith('- '))) return { kind: 'list', items: lines.map((l) => l.slice(2).trim()) };
    if (lines.length > 2 && lines.every((l) => l.startsWith('|')) && /^\|[\s:|-]+\|$/.test(lines[1])) {
      const cells = (l: string) => l.replace(/^\||\|$/g, '').split('|').map((c) => c.trim());
      return { kind: 'table', head: cells(lines[0]), right: cells(lines[1]).map((c) => c.endsWith(':')), rows: lines.slice(2).map(cells) };
    }
    if (/^\*[^*]+\*$/.test(b)) return { kind: 'lead', text: b.slice(1, -1) };
    return { kind: 'text', text: b };
  });
  const words = blocks.reduce((n, b) => n + (b.kind === 'text' || b.kind === 'lead' || b.kind === 'heading' || b.kind === 'subheading' ? b.text.split(/\s+/).length
    : b.kind === 'list' ? b.items.join(' ').split(/\s+/).length : 0), 0);
  return {
    slug, title: meta.title, seoTitle: meta.seoTitle, description: meta.description, published: meta.published,
    destinations: (meta.destinations ?? '').split(',').map((d) => d.trim()).filter(Boolean),
    hero: file(meta.hero), heroAlt: meta.heroAlt, blocks, minutes: Math.max(1, Math.round(words / 200)), words,
    // Optional search wording that readers do not see: meta keywords and the article's structured data.
    keywords: (meta.keywords ?? '').split(',').map((k) => k.trim()).filter(Boolean),
  };
}

const today = () => new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata' }).format(new Date());

/** A published story in one language, or null when it is not written in that language (or not yet due). */
export function story(locale: string, slug: string): Story | null {
  if (!/^[a-z0-9-]+$/.test(slug) || !(routing.locales as readonly string[]).includes(locale)) return null;
  let source: string;
  try {
    source = readFileSync(path.join(ROOT, slug, `${locale}.md`), 'utf8');
  } catch {
    return null;
  }
  const parsed = parse(slug, source);
  return parsed.published <= today() ? parsed : null;
}

/** Published stories in one language, newest first. */
export function stories(locale: string): Story[] {
  return readdirSync(ROOT, { withFileTypes: true }).filter((e) => e.isDirectory())
    .map((e) => story(locale, e.name)).filter((s): s is Story => s !== null)
    .sort((a, b) => b.published.localeCompare(a.published));
}

/** The link-preview picture: this language's own (scripts/story-og.mjs), or the hero photo if none was made. */
export function preview(locale: string, s: Story) {
  const own = `/stories/${s.slug}/og-${locale}.jpg`;
  const file = path.join(process.cwd(), 'public', own);
  return existsSync(file)
    // The size changes the address when the picture is redrawn, so chats and caches fetch it again.
    ? { url: `${own}?v=${statSync(file).size}`, width: 1200, height: 630, alt: s.title }
    : { url: s.hero, width: 1536, height: 1024, alt: s.heroAlt };
}

/** Canonical and language links, naming only the languages the story is written in. */
export function storyLanguages(slug: string) {
  return routing.locales.filter((l) => story(l, slug));
}
