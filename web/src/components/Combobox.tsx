'use client';

import { useId, useState } from 'react';
import { fuzzy, type Option } from '@/lib/fuzzy';

/** Type-ahead field. Submits the chosen option's value under `name` as part of an ordinary form. */
export function Combobox({ name, options, defaultValue = '', placeholder, empty }:
  { name: string; options: Option[]; defaultValue?: string; placeholder: string; empty: string }) {
  const id = useId();
  const initial = options.find((o) => o.value === defaultValue);
  const [text, setText] = useState(initial?.label ?? defaultValue);
  const [chosen, setChosen] = useState(initial?.value ?? '');
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const [upwards, setUpwards] = useState(false);
  // Open towards whichever side has room, so the list is never off screen.
  const show = (input: HTMLInputElement) => {
    const box = input.getBoundingClientRect();
    setUpwards(window.innerHeight - box.bottom < 300 && box.top > window.innerHeight - box.bottom);
    setOpen(true);
  };
  const matches = fuzzy(options, chosen ? '' : text);
  // Typed but not picked: submit the best match, or the text itself so the search can say nothing matched.
  const submitted = chosen || (text.trim() ? (matches[0]?.value ?? text.trim()) : '');

  const pick = (option: Option) => {
    setText(option.label);
    setChosen(option.value);
    setOpen(false);
  };

  return (
    <div className="relative">
      <input type="hidden" name={name} value={submitted} />
      <input className="field pr-12 font-semibold" role="combobox" aria-expanded={open} aria-controls={id} aria-autocomplete="list"
        aria-activedescendant={open && matches[active] ? `${id}-${active}` : undefined} autoComplete="off"
        placeholder={placeholder} value={text}
        onChange={(e) => { setText(e.target.value); setChosen(''); setActive(0); show(e.currentTarget); }}
        onFocus={(e) => { show(e.currentTarget); e.target.select(); }}
        onBlur={() => setOpen(false)}
        onKeyDown={(e) => {
          if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
            e.preventDefault();
            show(e.currentTarget);
            setActive((a) => Math.max(0, Math.min(matches.length - 1, a + (e.key === 'ArrowDown' ? 1 : -1))));
          } else if (e.key === 'Enter' && open && text.trim() && !chosen && matches[active]) {
            e.preventDefault();
            pick(matches[active]);
          } else if (e.key === 'Escape') {
            setOpen(false);
          }
        }} />
      {text && (
        <button type="button" aria-label="✕" className="absolute right-0 top-0 h-12 w-12 text-ink-muted"
          onClick={() => { setText(''); setChosen(''); }}>✕</button>
      )}
      {open && (
        <ul id={id} role="listbox" className={`ts-card ts-raised absolute left-0 right-0 z-20 max-h-72 min-w-[220px] overflow-auto py-1 ${upwards ? 'bottom-full mb-1' : 'top-full mt-1'}`}>
          {matches.length === 0 && <li className="px-4 py-3 text-sm font-normal text-ink-muted">{empty}</li>}
          {matches.map((option, i) => (
            <li key={option.value} id={`${id}-${i}`} role="option" aria-selected={i === active}
              // mousedown, not click: the input's blur would close the list first
              onMouseDown={(e) => { e.preventDefault(); pick(option); }} onMouseEnter={() => setActive(i)}
              className={`flex min-h-target cursor-pointer items-center justify-between gap-3 px-4 text-[15px] text-ink ${i === active ? 'bg-brand-tint' : ''}`}>
              <span className="font-medium">{option.label}</span>
              {option.hint && <span className="ts-data shrink-0 text-xs font-normal text-ink-muted">{option.hint}</span>}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
