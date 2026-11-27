export type Option = { value: string; label: string; hint?: string; terms: string[] };

const normalise = (s: string) => s.normalize('NFC').toLowerCase().replace(/[^\p{L}\p{M}\p{N}]+/gu, ' ').trim();

/** Edits needed to turn `query` into the start of `word` (so "kashmr" matches "kashmir", "rajsth" matches "rajasthan"). */
function prefixDistance(query: string, word: string): number {
  let previous = Array.from({ length: word.length + 1 }, (_, i) => i);
  for (let i = 1; i <= query.length; i++) {
    const current = [i];
    for (let j = 1; j <= word.length; j++) {
      current[j] = Math.min(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + (query[i - 1] === word[j - 1] ? 0 : 1));
    }
    previous = current;
  }
  return Math.min(...previous);
}

/** Lower is better; null means no match. */
function score(query: string, term: string): number | null {
  if (term === query) return 0;
  if (term.startsWith(query)) return 1;
  const words = term.split(' ');
  if (words.some((w) => w.startsWith(query))) return 2;
  if (term.includes(query)) return 3;
  const allowed = query.length >= 7 ? 2 : query.length >= 4 ? 1 : 0;
  if (!allowed) return null;
  const distance = Math.min(...[term, ...words].map((w) => prefixDistance(query, w)));
  return distance <= allowed ? 3 + distance : null;
}

/** Options matching what was typed, best first. Equal matches keep their given order. */
export function fuzzy(options: Option[], typed: string): Option[] {
  const query = normalise(typed);
  if (!query) return options;
  return options
    .map((option) => {
      const scores = option.terms.map((t) => score(query, normalise(t))).filter((s) => s !== null);
      return { option, best: scores.length ? Math.min(...scores) : null };
    })
    .filter((r) => r.best !== null)
    .sort((a, b) => a.best! - b.best!)
    .map((r) => r.option);
}
