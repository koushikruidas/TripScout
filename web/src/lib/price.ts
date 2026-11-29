/**
 * Every price is shown the same way: the amount, then what it includes in words. No symbols and no "comparable"
 * ranking (product owner, 2026-11-27; replaces DESIGN §4.1 and §4.5).
 */
export type Priced = { taxStatus: string; transportFareStatus: string; transportNote?: string };

/**
 * Message keys describing what this price includes or leaves out. Product owner's rule (2026-11-29): where the
 * source leaves GST or travel fare in doubt, say it is extra. The stored value stays UNKNOWN.
 */
export function priceNotes(p: Priced): string[] {
  const tax = p.taxStatus === 'INCLUDED' ? 'taxIncluded' : 'taxExtra';
  const transport = { INCLUDED: 'travelIncluded', PARTIALLY_INCLUDED: 'travelPartly' }[p.transportFareStatus] ?? 'travelExtra';
  return [tax, transport];
}
