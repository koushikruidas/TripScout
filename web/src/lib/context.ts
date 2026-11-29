/**
 * Where a visitor came from, carried on tour links so that "back" retraces the way: `from` names the kind of page
 * (operator, destination, home, on-request; none means search) and the rest identify it. Known keys only.
 */
const KEYS = ['from', 'destination', 'month', 'operator', 'maxDays', 'sort', 'scope'] as const;

export function searchContext(params: Record<string, string | undefined>): string {
  const query = new URLSearchParams();
  for (const key of KEYS) {
    const value = params[key]?.slice(0, 80);
    if (value) query.set(key, value);
  }
  return query.toString();
}
