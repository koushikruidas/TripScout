import type { Destination, Operator } from './api';
import type { Option } from './fuzzy';

/** Every name a place is known by (English, Bengali, other spellings) is searchable. */
export const destinationOptions = (destinations: Destination[], locale: string, hint: (d: Destination) => string): Option[] =>
  destinations.map((d) => ({
    value: d.slug,
    label: (locale === 'bn' && d.nameBn) || d.name,
    hint: hint(d),
    terms: [d.name, d.nameBn ?? '', ...(d.aliases ?? [])].filter(Boolean),
  }));

export const operatorOptions = (operators: Operator[]): Option[] =>
  operators.map((o) => ({ value: o.slug, label: o.name, terms: [o.name] }));
