/** The search a visitor came from, carried on tour links so that "back" returns to it. Known keys only. */
const KEYS = ['destination', 'month', 'operator', 'maxDays', 'sort'] as const;

export function searchContext(params: Record<string, string | undefined>): string {
  const query = new URLSearchParams();
  for (const key of KEYS) {
    const value = params[key]?.slice(0, 80);
    if (value) query.set(key, value);
  }
  return query.toString();
}
