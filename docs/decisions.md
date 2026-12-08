# TripScout: Decision Register

Quick lookup. The full rationale is in `docs/blueprint-v3.1.md` (Part B) and `docs/design-blueprint-mapping.md`.

## Settled technology (do not reopen)
Java 21 + Spring Boot 3 modular monolith (Spring Modulith) · PostgreSQL 16 (`pg_trgm` only) + Flyway · OpenAPI-first REST (`contracts/openapi.yaml` is the single source; springdoc generation disabled) with generated TS types · Next.js App Router + TS + Tailwind + shadcn/ui + next-intl, SSR/ISR · S3-compatible storage · Docker Compose + Caddy + Cloudflare · Spring Scheduler + ShedLock · hybrid relational + typed JSONB · TourPackage → PackageVariant → TourDeparture → FareOption · auto-publish by default, exception-based review.

## Blueprint decisions D1–D11 (approved 2026-11-27)
| # | Decision | Final |
|---|---|---|
| D1 | Sources for M0 and the slice | Only the 6 selected Dolphin brochures (Arunachal, Dooars, East Sikkim Silk Route, Gujarat with Diu, Kashmir SXR–SXR, Kashmir with Vaishnodevi), allowlisted by fileId from Drive folder `1kCS_EVyGnAyPurCXJsSSQJzda2ceNKof`. The 30–40 set (≥3 operators) is added only through controlled M0 batches. **Still to confirm: the folder belongs to Dolphin Travels.** |
| D2 | Itinerary required to publish | **No.** A missing or partial itinerary is shown honestly, never invented |
| D3 | Departures missing from the newest document | Retain as NOT_IN_LATEST_RETAINED. Withdraw only on a confirmed FULL_REPLACEMENT or an explicit withdrawal *(see R7/R10)* |
| D4 | Price change on revision | Auto-apply within ±20%. Beyond that, withhold the fare and create a MATERIAL_CHANGE item |
| D5 | Source trust | New sources start in PROBATION (first 3 packages reviewed) → ON. OFF/TAKEDOWN retained. Public does not mean trusted |
| D6 | Price ranking across bases | Only comparable fares are ranked *(refined into the design's lanes, see mapping §1)* |
| D7 | Original brochures | Link to the source only. Private copies kept for provenance, purged on takedown |
| D8 | Accuracy targets | Provisional. Confirmed or revised in the M0 report, with sample sizes and intervals |
| D9 | LLM budget | Set after the M0 cost model |
| D10 | Domain/brand, hosting | **OPEN** |
| D11 | Google ratings | **Changed 2026-11-28 (product owner):** shown in the MVP on each operator's page, in Google's own Places UI Kit component. Only `google_place_id` is stored (blueprint A8). TripScout users' own operator ratings come later (not designed) |

## Design ↔ blueprint open items R1–R16 (must be decided before M3/M4; they don't block M0)
| # | Question | Proposal (not decided) |
|---|---|---|
| R1 | `≈` unconfirmed price / fact state: there is no published-unconfirmed state in the blueprint | Add `source_qualifier` + ACCEPTED_UNCONFIRMED, used for source-hedged prices ("Tentative") only. Vision-only values stay withheld |
| R2 (for Kundu Special, see blueprint amendment A5) | `?`: may an amount with an unknown pricing basis be published? | Your call. The blueprint currently withholds it |
| R3 | Which lane, if any, holds packages with only `—` prices? | Your call |
| R4 | Seat-report stale threshold | 14 days (the design's assumption) |
| R5 | Does SOLD_OUT decay to "Ask operator" when stale? | Your call |
| R6 | POSTPONED has no design chip | Show "Ask operator" until a new date is stated |
| R7 | Missing-from-latest: the design makes it a critical, publish-blocking item; the blueprint makes it non-blocking | Options: (a) design, (b) blueprint, (c) block only that departure's state change |
| R8 | "Confirmation required" implies operator outreach, but the settled decision is no outreach | Your call: is outreach now in scope? |
| R9 | What counts as cancellation evidence, and who may attach it (DESIGN Q5)? | Your call |
| R10 | FULL_REPLACEMENT auto-withdraws (correction #3), but the design never auto-withdraws | Your call |
| R11 | Can an occupancy header on another page within the same segment bind (as a warning)? | Allow, with a confidence cap |
| R12 | Scope of "Publishing blocked": unit or package | The scope of the failing gate. Never force-publish |
| R13 | Compare panel: P1 in the blueprint, present in the design | Your call: move into M4? |
| R14 | "Saved" mobile tab (P2, no accounts) | Drop for launch, or use device-local storage |
| R15 | Per-tour photo galleries vs licensed-images-only | Place-based licensed images; sourcing plan needed (DESIGN Q1) |
| R16 | Default comparison basis "GST incl. · travel from Kolkata" may push most tours into `≠` | Decide after the M0 lane-distribution data |

## Decided during M0 (2026-11-27; evidence in docs/m0/poc-parsing.md)
| # | Decision |
|---|---|
| D12 | If no duration is stated and the day table is complete and numbered 1..N, `duration_days = N`, marked as taken from the itinerary table, with evidence. Nights stay unknown. Otherwise HOLD |
| D13 | Fares are **per person, by room occupancy**: single, double (two adults sharing a room), triple. In any PER PERSON price list, single, double and triple fares are ADULT unless the line says child (named normalisation rule; widened 2026-11-27, no separate child fares needed). Child fares are separate fare options by age band and bed/seat basis |

## Product owner, 2026-11-27: price symbols (replaces DESIGN §4.1 and §4.5 on the public site)
**No price symbols anywhere.** Every price is shown the same way, with what it includes in words. Search is one list; "Lowest price" sorts all prices even though their inclusions can differ, and a note above the list says so. This also relaxes PRD §6.3 (never compare different bases) and resolves R16 (no comparison basis). Supersedes the earlier "only =" decision.

## Product owner, 2026-11-27: logo
The header wordmark (`web/public/brand/wordmark.png`) and tab icons (`web/src/app/icon.png`, `apple-icon.png`) come from the owner's "TripScout Compass Logo". This replaces the ring-and-rails mark of DESIGN §4.9. A vector (SVG) original is still wanted; site colours have not been matched to the logo.

## Operator onboarding threshold (product owner, 2026-11-28)
Onboard West Bengal operators whose Google listing has at least 300 ratings and a rating above 3.8 (tightened the same day from "more than 300, above 3"), where their own sources give what the site needs. Checked at onboarding time only; Google ratings are never stored. It applies to listed operators too (owner, 2026-11-28): Discover India Tourism and Ananya Special were unlisted (`unlist-operator`; nothing deleted).

## Operator ranking (product owner asked 2026-11-28; formula proposed by Claude, to confirm)
Among operators passing the threshold: `score = (n × rating + 1000 × 4.0) / (n + 1000)`, so many ratings count for more than a high rating from few. Top 20 besides Kundu Special and Dolphin Travels wanted (10 if 20 is not possible). Computed at onboarding time only; ratings and scores are not stored.
OPEN: Sweet Happy Journey (published) ranks outside the top 20.

## Product owner, 2026-11-28
- ~~Domestic tours only for now.~~ (Superseded 2026-11-29: international tours of listed operators are added.) International group tours are planned for later; don't onboard or publish them yet. Today they are held only because foreign places are not in the place list, so don't add foreign place names.
- **Every operator onboarded gets the Google rating box** on its page (as Dolphin Travels and Kundu Special). Set its `google_place_id` as part of onboarding, only where the listing's website matches the operator's; ask when it doesn't or when there are several offices.
- **Dates on request** (2026-11-28): tours published without any date are listed in a separate section, though the product is about fixed departures (blueprint A11).
- **GST and travel fare in doubt are shown as extra** (product owner, 2026-11-29), not "call to confirm". Display only: stored values stay UNKNOWN. This goes beyond what the source states and departs from the "never infer" rule.
- **Operators from all India** (product owner, 2026-11-29): no longer limited to West Bengal; pick operators that publish departures, then rank by rating and number of ratings. Domestic only.

- **2026-11-29 (owner): domestic and international tours are shown apart.** By the main destination (places typed COUNTRY are abroad, Nepal and Bhutan included). Home and Destinations have two sections, Find tours has All / Domestic / International, operator and dates-on-request pages are grouped.
- **2026-11-29 (owner): the site is no longer described as Kolkata/Bengal only.** Home eyebrow reads "Group tours across India and abroad"; "not every tour/operator" drops "in Bengal". The comparison basis in DESIGN.md (travel from Kolkata) is unchanged and needs a decision when comparison is built.

## Product owner, 2026-12-07: deployment
- **Same VM as BunnyCal, kept as separate as possible**, with images on **public Docker Hub**. This replaces blueprint v3.1's GHCR and TripScout-owned Caddy: BunnyCal's Caddy is the only proxy. No Cloudflare and no separate worker yet.
- **The site is public from the first deployment**, with no preview password. This supersedes CLAUDE.md's "nothing published publicly". Open items: `docs/deployment.md` §7.

## Product owner, 2026-12-07: Bengali type
- **Anek Bangla for headings (700 at most), Hind Siliguri for everything else**, replacing Noto Sans Bengali. Body line height stays 1.75; headings 1.35. `design/DESIGN.md` and the tokens are updated.
- **2026-12-08 (owner): Bengali digits use Noto Sans Bengali** (loaded for ০–৯ only). Hind Siliguri's ১ was not readable in prices.
- **2026-12-08 (owner): the operator must be easy to see** wherever a tour is shown, in both languages and layouts: initials badge and bold name, not small print.
- **2026-12-08 (owner): the tour page shows the day-by-day plan before the dates**, and dates as a month grid instead of one row each.
- **2026-12-08 (owner): search engines may list the site** (`INDEXABLE` in `web/src/lib/seo.ts`), with these still open: no legal or privacy pages or consent, footer says "participating operators" though none has agreed, nightly source check off, Bengali unreviewed.
