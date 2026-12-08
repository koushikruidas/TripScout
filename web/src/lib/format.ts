const tag = (locale: string) => (locale === 'bn' ? 'bn-IN' : 'en-IN');

export const money = (amountMinor: number, locale: string) =>
  new Intl.NumberFormat(tag(locale), { style: 'currency', currency: 'INR', maximumFractionDigits: 0 }).format(amountMinor / 100);

export const num = (n: number, locale: string) => new Intl.NumberFormat(tag(locale)).format(n);

const date = (value: string, locale: string, options: Intl.DateTimeFormatOptions) =>
  new Intl.DateTimeFormat(tag(locale), { timeZone: 'Asia/Kolkata', ...options }).format(new Date(value.length === 10 ? `${value}T12:00:00+05:30` : value));

export const shortDate = (v: string, l: string) => date(v, l, { day: 'numeric', month: 'short', year: 'numeric' });
export const dayMonth = (v: string, l: string) => date(v, l, { day: 'numeric', month: 'short' });
export const longDate = (v: string, l: string) => date(v, l, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
export const dayNumber = (v: string, l: string) => date(v, l, { day: 'numeric' });
export const weekdayShort = (v: string, l: string) => date(v, l, { weekday: 'short' });
export const weekday = (v: string, l: string) => date(v, l, { weekday: 'long' });
export const monthName = (yyyyMm: string, l: string) => date(`${yyyyMm}-01`, l, { month: 'short', year: 'numeric' });

/** A dialable number from what the operator printed; "…8968/0412" keeps the first number only. */
export function telHref(value: string) {
  const digits = value.split('/')[0].replace(/\D/g, '');
  return `tel:${digits.length === 12 && digits.startsWith('91') ? '+' : ''}${digits}`;
}

export const httpHref = (value: string) => (/^https?:\/\//.test(value) ? value : `https://${value}`);
