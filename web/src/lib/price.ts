/**
 * Every price is shown the same way: the amount, then what it includes in words. No symbols and no "comparable"
 * ranking (product owner, 2026-11-27; replaces DESIGN §4.1 and §4.5).
 */
export type Priced = { taxStatus: string; transportFareStatus: string; transportNote?: string };

/** Message keys describing what this price includes or leaves out. */
export function priceNotes(p: Priced): string[] {
  const tax = { INCLUDED: 'taxIncluded', EXCLUDED: 'taxExtra' }[p.taxStatus] ?? 'taxUnknown';
  const transport = { INCLUDED: 'travelIncluded', EXCLUDED: 'travelExtra', PARTIALLY_INCLUDED: 'travelPartly' }[p.transportFareStatus]
    ?? 'travelUnknown';
  return [tax, transport];
}
