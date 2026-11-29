/** The operator list's filters and sort, carried through operator and tour pages so that "back" restores them. */
export type OperatorFilters = { destination?: string; month?: string; sort?: 'DEPARTURE' | 'TOURS' };

export function operatorFilters(query: Record<string, string | undefined>): OperatorFilters {
  return {
    destination: query.destination?.slice(0, 80) || undefined,
    month: query.month && /^\d{4}-(0[1-9]|1[0-2])$/.test(query.month) ? query.month : undefined,
    sort: query.sort === 'DEPARTURE' || query.sort === 'TOURS' ? query.sort : undefined,
  };
}

export function withQuery(path: string, params: Record<string, string | undefined>): string {
  const query = new URLSearchParams(Object.entries(params).filter((e): e is [string, string] => !!e[1])).toString();
  return query ? `${path}?${query}` : path;
}
