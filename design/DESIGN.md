# TripScout — Design Spec v3 (final)

TripScout is a **discovery and comparison** site for fixed-departure group tours from Kolkata and West Bengal, in English and Bengali.
It is **not** a booking or payment platform: the main action everywhere is contacting the operator directly.

This folder is the design handoff:

| Path | What it is |
|---|---|
| `DESIGN.md` | This spec. The source of truth for behaviour, wording and rules. |
| `tokens/tokens.json` | Design tokens (colour, type, space, radius, shadow, price/availability/fact states). |
| `tokens/tokens.css` | The same tokens as CSS variables, plus ready primitives (`.ts-card`, `.ts-pk--*`, `.ts-av--*`, `.ts-fact--*`). |
| `tokens/tailwind.preset.js` | Tailwind preset that mirrors the tokens. |
| `screens/**.html` | Static reference screens. Open them in a browser and match them visually. **They are not production code**: inline styles, no components, sample data. |

All operators, tours, prices, dates, seat notes and counts in the screens are **illustrative sample data**.

---

## 1. Product rules (non-negotiable)

Each of these must be visible in the UI. Never relax them for visual reasons.

1. **No live inventory.** Seat information is only what an operator reported, always shown with its date. Never write "available now", "in stock" or "book now".
2. **Scheduled ≠ seats.** A scheduled departure with no seat report shows **Ask operator**.
3. **Sold out and cancelled are different states** with different wording and styling (see §4.2).
4. **Missing from the latest brochure ≠ cancelled.** It moves through *Missing from latest source → Confirmation required → Confirmed cancelled*, and the last step needs evidence (see §6.3).
5. **Unconfirmed prices never look confirmed.** They never enter "lowest price" ranking.
6. **Prices are compared only on the same basis**: per adult, twin sharing, GST included, travel from Kolkata. Anything else goes in a separate lane.
7. **Missing itinerary information is shown honestly** ("Not detailed in brochure"), never filled in or hidden.
8. **Old departures are kept and labelled** (Past / archived), never silently deleted.
9. **Every fact shows when it was last checked.**
10. **The directory is not complete.** Say "participating operators" or "listed tours". Never "all tours in Bengal".
11. **Operator contact (Call / WhatsApp) is the primary action** on tour and operator pages. Ads, if any, are labelled and never placed inside result lists.

---

## 2. Visual direction

Predominantly white, spacious and photographic, with a premium editorial feel. The palette and fonts stay recognisably TripScout.

- **Colour by area:** white ≈ 78%, mist grey ≈ 12%, Hooghly green ≈ 6%, marigold ≈ 2%, status red ≈ 2%.
- **No** dark page sections, coloured section backgrounds, gradient washes or decorative shapes behind content.
- Green is for **actions** and the **"comparable"** badge. Marigold marks **something to notice** (dots, the "lowest" tag, chart highlights) and is never a fill larger than a chip.
- **Three surfaces only:**
  - **Flat:** `surface.mist`, no border. Filters, footer, table header rows.
  - **Card:** white, 1px `line.default`, radius 18, no shadow. Tour cards, tables.
  - **Raised:** card plus `shadow.raised`. **At most one per view:** the search bar, the contact card, the compare panel or a bottom sheet.
- Hierarchy comes from **type and whitespace**, not boxes. Don't wrap every section in a card.
- **Section rhythm:** 96px between sections on desktop, 48px on mobile. Content max width 1280px, gutter 40px (16px on mobile).

### Photography
- Use real destination photography, inset on white with rounded corners: hero radius 28, cards 18–20, small photos 14.
- Crops: hero 21:9, destination and featured cards 4:5 (≈340px tall on desktop), gallery 3:2, search-result thumbnails ≈230×190.
- Text goes **beside or below** photos. The one exception is a hero headline, which sits on a soft lower fade (`rgba(16,32,30,0) → .55`).
- One colour grade: natural, slightly warm, no filters. No stock models posing. Never put prices on photos.
- The geometric mountain illustration is kept **only** for the brand, icons, empty states and loading placeholders (`surface.photo` fill), never as a stand-in for destination photos.
- The reference screens show photo slots (light grey with a "PHOTO · …" caption); each caption is the shot brief for that slot.

### Type
| Role | Font | Desktop | Mobile |
|---|---|---|---|
| Display / hero | Bricolage Grotesque 800 | 76/0.98, −0.04em | 32/1.05 |
| H1 | Bricolage 800 | 60/1 | 32/1.05 |
| H2 section | Bricolage 800 | 44/1.1 | 22/1.2 |
| H3 card title | Bricolage 600 | 25/1.2 | 21/1.2 |
| Body | Inter 400 | 15–17/1.6 | 15/1.55 |
| Data: every date, price, count | IBM Plex Mono, tabular-nums | — | — |
| Label | Plex Mono 500, 11px, uppercase, 0.14em | — | — |
| Bengali display | Anek Bangla 600–700, line-height 1.35, no letter spacing | — | — |
| Bengali body, labels, buttons | Hind Siliguri, line-height 1.75, no letter spacing | — | — |
| Bengali digits ০–৯ in body text, prices and dates | Noto Sans Bengali (loaded for digits only) | — | — |

---

## 3. Formatting conventions

- **Currency:** INR with Indian grouping: `₹1,08,500` (en) and `₹১,০৮,৫০০` (bn). Use `Intl.NumberFormat('en-IN')` / `('bn-IN')`.
- **Dates:** `14 Mar 2027` (short), `Sunday, 14 March 2027` (long), `রবি, ১৪ মার্চ ২০২৭` (bn). Day before month, never US order.
- **Bengali numerals:** Bengali digits in the bn interface for now (open question §10).
- **Durations:** "8 nights · 9 days" (8N/9D is acceptable in dense tables).

---

## 4. Core components

### 4.1 Price + price class (`.ts-pk--*`)
Every displayed price carries a 22px symbol badge and, where space allows, a plain-language label.

| Class | Symbol | Badge | Amount style | Traveller label | Ranked? |
|---|---|---|---|---|---|
| comparable | `=` | green fill, white symbol | ink, 600 | "Same basis — compare directly" | **Yes. The only class that can be called "lowest".** |
| different | `≠` | 1.5px solid muted | secondary, 600 | "Includes different things" + each difference listed with a marigold dot, e.g. "GST 5% not included", "Train, not flight" | No. Own lane. |
| unconfirmed | `≈` | 1.5px dashed accent-ink | accent-ink, 500, dashed underline, prefixed "≈" | "Brochure price · not confirmed" | Never |
| unknown | `?` | 1.5px dotted | muted, 500 | "Price basis unclear" (e.g. "per person? which room?") | Never |
| unavailable | `—` | grey fill | — (no amount) | "Not available" | Hidden. No "from" price. |

The comparison basis is the user's setting (default: per adult · twin room · GST included · travel from Kolkata). It is always stated above results: "Comparing on …".

### 4.2 Availability chip (`.ts-av--*`)
| State | Exact wording | Style | When |
|---|---|---|---|
| reported | `Seats reported · 24 Nov` | green tint, green dot | Operator reported seats, with date |
| few | `6 seats reported · 24 Nov` | marigold tint, marigold dot | Only if the operator gave a number |
| ask | `Ask operator` (or `Ask operator · not in latest brochure`) | outline | Unknown, stale, or confirmation required |
| sold | `Sold out · reported 20 Nov` | grey fill | Operator explicitly said sold out |
| cancelled | `Cancelled · operator confirmed 20 Nov` | red tint; date struck through in lists | Explicit evidence or operator confirmation only |

Pages carry a short note near departure lists: *"Seat notes are operator-reported, not live."*

### 4.3 Buttons
- **Primary:** green fill, white text, radius 12, min-height 48 (56 for the main contact action).
- **Secondary:** white with a 1.5px green border.
- **Quiet:** white with a 1px control border.
- Contact actions are always **two buttons: "Call {operator}" (primary) and "WhatsApp" (secondary)**, followed by the line *"You book and pay the operator directly."*

### 4.4 Tour card (search results)
White card, 16px padding, laid out in three zones (they stack on mobile):
1. A rounded photo (≈230px wide), with an optional `LOWEST ON SAME BASIS` tag (white pill, accent-ink text) on the first ranked result only.
2. Operator block (initials badge, name in bold 17px brand colour, "checked {date}" under it), never small print; tour title (H3, links to the tour); route and nights · transport; availability chips for upcoming dates.
3. Separated by a 1px left rule: the price with its class and label, any difference list, **View tour** (primary) and a **Compare** checkbox (48px target).

### 4.5 Result lanes
Search results are grouped, in this order, each lane with a 30px badge, a title and a one-line explanation:
1. `=` **Same basis**: "N tours · ranked by price, lowest first"
2. `≠` **Includes different things**: "real prices, but not ranked against the list above"
3. `≈` **Not confirmed yet**: "brochure-only or unclear basis · never ranked" (holds both ≈ and ? cards)

Lanes are separated by a 1px rule and 12px of space, not by coloured panels. Sorting applies **within** a lane.

### 4.6 Compare panel
A raised white card with a table: a label column, then one column per tour. The price row shows each price with its badge; "lowest" appears only among `=` prices. Rows that differ from the basis (GST, travel) show a marigold dot and accent-ink text. Below the table: *"'Lowest' is only given among prices on the same basis."*

### 4.7 Departure & fare selector (tour page)
- **Month tabs**, then a grid of that month's dates (min-height 64, radius 14): day number (mono) and weekday. A price appears on each date only when prices differ within that month.
- The **selected** date has a 2px green border plus a soft shadow. Sold-out and cancelled dates stay listed but muted and labelled; a cancelled date is struck through in red.
- **Below the grid:** a fare panel for the selected date, with the long date, one row per occupancy (Twin, Triple, Single, Child 5–11) each with its badge, a basis sentence (green for `=`, accent-ink for `≈`) and a primary button: "Ask about {date}".
- **Dates with no price** (ask/sold/cancelled) replace the fare list with one honest sentence, e.g. *"This date was in the previous brochure but not the latest one. It may still run — please ask the operator before planning around it."*
- **Mobile:** the same grid, four across (three when prices are shown). The bottom bar's date links to it.

### 4.8 Itinerary
- **Desktop:** a 4-column grid of day groups, each with a photo, the day label (mono, muted), a title and one sentence.
- **Mobile:** a vertical timeline with 12px dots and 2px connectors.
- **A gap** (stop with no detail) has a dashed outline or dot, accent-ink text and the wording "Not detailed in brochure".

### 4.9 Header / navigation
- **Desktop header:** white with a bottom hairline. Logo (ring-and-rails mark plus the "TripScout" wordmark); nav (Find tours · Destinations · Leaving soon · How we check); an EN / বাংলা segmented toggle; "Compare · N".
- **Mobile:** a bottom tab bar (Discover · Search · Compare · Saved, with a marigold count badge on Compare) and a sticky search pill at the top.

### 4.10 Footer (every public page)
A mist background with the trust statement, which must stay:
> "A discovery and comparison service — not a booking or payment platform. You contact operators directly. Our directory covers participating operators and may not include every tour."

---

## 5. Screens

Open each reference file and match its section order and hierarchy.

### Desktop public
- **Home** (`screens/desktop/home.html`):
  - Headline "Compare group tours from many operators, in one place." plus a two-line explanation (en + bn).
  - A 21:9 hero photo with the raised search bar (Where to · Leaving from · When · Budget per adult · **Compare tours**) overlapping its bottom edge.
  - A trust row: `=` Prices on the same basis · Original brochure for every tour · You contact the operator.
  - Then: popular destinations (4 photo cards) → upcoming departures (a list in one card) → browse by style (5 photo tiles) → how it works (3 columns, line icons) → footer.
- **Search** (`screens/desktop/search.html`): search chips → a mist filter panel on the left (month, nights, getting there, meals, operator, style) → results header with sort → the "Comparing on" basis bar → lanes (§4.5) → compare panel.
- **Tour** (`screens/desktop/tour.html`):
  - Back link → gallery (1 large photo plus 4 small, with a "View 18 photos" button) → two columns.
  - **Main column:** title block (operator link, en + bn title, 4 icon facts) → quick links (day by day, dates and prices, included) → **Day by day** → **Choose a departure** (§4.7) → What's included / Not included → Payment / Cancellation.
  - **Side column:** raised contact card (price, Call, WhatsApp, the booking note) → operator card → original brochure card.
- **Destination** (`screens/desktop/destination.html`): photo hero with the name in en + bn → intro and 3 facts → "When groups go" monthly bar chart → most compared tours → who runs these tours (listed operators, with the note "participating operators only").
- **Operator** (`screens/desktop/operator.html`): identity (initials avatar, en + bn name, location, since) plus a raised contact card → stats row (marked illustrative) → their tours → "Where our information comes from" source table.

### Mobile (390pt wide)
- **Search** (`screens/mobile/search.html`): sticky search pill plus a filter button with a count → sort chips → result count and basis → lanes with stacked cards (photo on top) → bottom tab bar. Filters open as a full-height bottom sheet (not drawn).
- **Tour** (`screens/mobile/tour.html`): a full-bleed swipe gallery with a counter → title, fact chips and quick links → timeline → month tabs and date grid with the chosen date's fares → accordions (included / not included / payment & cancellation) → operator row → a **persistent bottom bar** with the selected price, its class and the date, plus **Contact operator** (56px).
- **Contact sheet, Bengali** (`screens/mobile/contact-bn.html`): a bottom sheet over a dimmed page → operator → departure summary with price class and seat note → **ফোন করুন** (primary) / **হোয়াটসঅ্যাপে লিখুন** → the no-booking note.

### Studio (admin)
- **Evidence inspector** (`screens/studio/evidence.html`): the brochure page on the left (numbered pins on each extracted cell) → the fact list in the middle (pin, value, fact-state pill; the selected fact shows source text, normalised value, occupancy, link path and the checks) → the decision column on the right (public preview, Keep unconfirmed / Correct / Withhold / Reject). "Confirm" is unavailable when the source says "Tentative", and the screen says why.
- **Package editor** (`screens/studio/package-editor.html`): a departures and fares grid where every cell shows its fact state → the missing-departure row with its 3-step state (§6.3) → a validation card (critical / warnings / passed) → a "Publishing blocked" card with a disabled Publish button → a source brochure link.
- **Revisions** (`screens/studio/revisions.html`): a v2 → v3 diff table with a status per row (a missing date shows "Confirmation required", never "cancelled") → publish history with Roll back.

---

## 6. Studio rules

### 6.1 Fact states (`.ts-fact--*`)
| State | Symbol | Public behaviour |
|---|---|---|
| Source-confirmed | ✓ | Shown |
| Admin-corrected | ✎ | Shown; the original value and the admin's note are kept |
| Unconfirmed | ≈ | Shown as ≈, never ranked |
| Withheld | ⊘ | Hidden from public, kept for review |
| Rejected | ✕ | Discarded (e.g. OCR misread); kept in the audit trail |

These are small pills (11px mono, uppercase, white with a coloured border). Never colour a whole row by state.

### 6.2 Validation gates
- **Critical:** blocks publishing. **No override.** Show a red dot plus red label in the validation list, and a "Publishing blocked" card (inset red top rule) with a disabled Publish button.
- **Warning:** publishable, with a note (marigold dot).
- **Passed:** a quiet "N checks passed".
- A critical failure must **never** look like an ordinary publishable state.

### 6.3 Missing departures
1. **Missing from latest source:** detected automatically when a new brochure version lacks a previously listed date. Raises a critical item.
2. **Confirmation required:** the admin has asked the operator. The public page shows "Ask operator · not in latest brochure".
3. **Confirmed cancelled:** only after evidence is attached (operator confirmation or a reliable source). The public page then shows the cancelled chip.

The previous record and its history are always kept. Admins cannot jump straight to "cancelled" by inference.

### 6.4 New-source rule
The **first 3 packages** from a new source require manual review before publishing. Show this as three package cards: reviewed / in review / waiting.

### 6.5 Studio look
- White shell: a 60px top bar and a 220px white side nav with a hairline border; the active item uses brand tint with green text.
- Tables are white cards with a mist header row. The original PDF is always one click away.

---

## 7. Responsive & touch

- **Breakpoints:** compact < 600, medium 600–1024, expanded > 1024.
- Touch targets ≥ 48px (primary 56px). Nothing essential may depend on hover; photo credits and tooltips must be reachable by tap.
- **Filters:** a side panel on desktop becomes a full-height bottom sheet on mobile, with "Show N tours" as its live-count button.
- **Departure table:** columns on desktop become stacked rows on mobile, and tapping a row expands its fares. Never use horizontal scroll for core data on mobile.
- **Contact:** a side card on desktop becomes a persistent bottom bar on mobile, which opens the contact sheet.
- **Tokens:** semantic names map to dp/sp on Android and pt/Dynamic Type on iOS.

## 8. Bengali

- Design Bengali as a first-class layout, not a translation pass. Allow about 30% more text length; buttons grow in height and never truncate.
- Use Anek Bangla for display and Hind Siliguri for everything else, at +1px over the Latin size with line-height 1.7–1.75.
- `lang="bn"` on Bengali content. URLs carry `/bn/` so shared links open in the sender's language.
- Bengali labels used in the screens:
  - একই ভিত্তি — সরাসরি তুলনা করা যায় (same basis)
  - ৬টি আসন জানিয়েছেন (seats reported)
  - ফোন করুন (call)
  - হোয়াটসঅ্যাপে লিখুন (WhatsApp)
  - TripScout বুকিং বা পেমেন্ট নেয় না (no booking note)

## 9. Accessibility

- Text contrast ≥ 4.5:1. `text.muted` #5A6663 on white is 6:1; `accentInk` #8A5200 on white is 5.6:1. Never put marigold #F0A630 text on white.
- States are never conveyed by colour alone: every badge has a symbol **and** words, and borders differ (solid / dashed / dotted).
- Use real `<button>`, `<a href>`, `<input>` + `<label>`, a visible 2px green focus ring, and `aria-label` on icon-only buttons.

## 10. Open questions (product owner)

1. Photography: licensed stock or commissioned? This affects crops, grade and whether photo credits are shown.
2. Does any operator offer a waitlist? If not, remove "You can ask to join a waitlist" from the sold-out message.
3. How old can a seat report be before it becomes "Ask operator"? The design assumes about 14 days.
4. Should travellers be able to change the comparison basis (e.g. "train included")? The control is present but not designed further.
5. Who can attach cancellation evidence, and what counts (a phone note, or written only)?
6. Bengali digits always, or a user setting?
