# Design ↔ Blueprint Mapping

Reconciles the final UI design (`design/DESIGN.md`, v3) with the technical blueprint (`docs/blueprint-v3.1.md`).

**Precedence:** the blueprint wins on data model, pipeline and decision rules. `design/DESIGN.md` wins on UI, copy and visual style. Where a design rule implies data or decision behaviour that differs from the blueprint, **neither silently wins**: the item stays **OPEN** here, and in `docs/decisions.md` (R1–R16), until the product owner decides.

Status legend: **ALIGNED** = maps directly · **ADAPT** = additive blueprint/API change, no change to decision rules · **OPEN** = conflict needing a decision.

None of the OPEN items blocks M0 (backend only). All must be resolved before M3 (Studio) and M4 (public site).


## 1. Price classes (DESIGN §4.1, §4.5) vs `is_comparable` / `basis_code` / WITHHELD (§3.6, §6.3)
The design's `=` depends on the **user's selected basis** (default: per adult · twin · GST included · travel from Kolkata). That makes the class a **query-time** result, while the blueprint stores a fixed `is_comparable`. The proposed mapping, computed per offer against the selected basis:

| Class | Mapping | Status |
|---|---|---|
| `=` | Every basis dimension is known (passenger ADULT, occupancy DOUBLE, PER_PERSON, INR, tax, transport, travel-from) **and** equals the selected basis | ADAPT: `is_comparable` becomes `basis_known`, the class is computed at query time, search takes a `basis` parameter (default from config), and a **travel-from dimension** is added to `basis_code` (joining point or start place, plus transport inclusion) |
| `≠` | All basis dimensions known, but some differ (GST excluded, train fare extra, triple room). The difference list comes from those dimensions | ADAPT. Note that D6 changes into the design's **lanes**: sorting happens within each lane, and "lowest" only applies in `=` |
| `≈` | The source itself qualifies the price ("Tentative", "approx", "subject to change"), the evidence is verified, and the fare is **shown publicly but never ranked** | **OPEN-1 (R1)**: the blueprint has no "published-unconfirmed" fare state; today it either publishes or withholds. Proposal: add `source_qualifier` + fact state UNCONFIRMED **for source-hedged prices only**. Tier-C (vision-only) values stay WITHHELD, not `≈`. Also, the lane-3 text "brochure-only" needs a copy check: verified brochure prices are `=`/`≠` in the blueprint |
| `?` | Amount verified, but a basis dimension is UNKNOWN (tax, transport, occupancy, **or pricing basis**) | **OPEN-2 (R2)**: blueprint §6.3 treats pricing basis as CRITICAL (fare withheld if unknown), while the design shows "per person? which room?" as `?`. You need to decide whether an amount with an unknown pricing basis may be published as `?` |
| `—` | No publishable fare for that date: WITHHELD, none extracted, SOLD_OUT/CANCELLED | ALIGNED. Copy: the blueprint's "Price not published, contact operator" gives way to the design's "Not available" (design wins on copy) |
| Lane placement | The package goes into the lane of its best offer: `=` → lane 1, else `≠` → lane 2, else `≈`/`?` → lane 3 | ADAPT (search API returns `priceClass` + lane) |
| Package with **only `—`** | The design doesn't say which lane, if any, these appear in | **OPEN-3 (R3)** |

## 2. Availability wording (DESIGN §4.2) vs `departure_status` + stale decay
| Design chip | Blueprint | Status |
|---|---|---|
| `Seats reported · {date}` | SEATS_AVAILABLE; date = `status_observed_at` | ADAPT: define the date as the **date of the source statement** (the document's stated or updated date, else `retrieved_at`) |
| `{n} seats reported · {date}` | No seat count in the schema | ADAPT: add a nullable `reported_seats` (with evidence) to `tour_departure` |
| `Ask operator` | SCHEDULED, UNKNOWN, decayed statuses | ALIGNED. **OPEN-4 (R4)**: the stale threshold. The blueprint's `availability_stale_days` has no value yet, and DESIGN open question 3 assumes ~14 days |
| `Ask operator · not in latest brochure` | NOT_IN_LATEST_RETAINED | ALIGNED on wording. The design shows it **immediately**, the blueprint only after `retained_stale_days`, so the design wins on display (copy/UI). See 18.3 |
| `Sold out · reported {date}` | SOLD_OUT | ALIGNED. **OPEN-5 (R5)**: should SOLD_OUT also decay to "Ask operator" after the stale threshold? |
| `Cancelled · operator confirmed {date}` | CANCELLED with explicit evidence | ALIGNED. Copy note: when the evidence is a statement in the brochure rather than an admin-attached confirmation, "operator confirmed" may need a variant |
| (none) | POSTPONED | **OPEN-6 (R6)**: the design has no POSTPONED chip. Proposal: show "Ask operator" until a new date is stated |
| "Past / archived" kept and labelled (DESIGN rule 8) | EXPIRED/ARCHIVED departures are excluded from the public API | ADAPT: package detail also returns recent past departures, labelled "Past". Search stays future-only |
| "Every fact shows when last checked" | `last_verified_at` exists on departures only | ADAPT: expose last-checked for fares and other units (from their evidence or revision dates) |

## 3. Missing departures (DESIGN §6.3) vs `source_presence` (§6.4 rows 14–15, §7.3)
| Design | Blueprint v3.1 | Status |
|---|---|---|
| 1. *Missing from latest source*: detected automatically, **raises a critical item**, and the package editor shows "Publishing blocked" | NOT_IN_LATEST_RETAINED, **informational, no review item**, auto-publishing continues | **OPEN-7 (R7)**: a direct conflict. The design's rule means every brochure revision that drops a date blocks publishing until a human acts, which works against the exception-only operating goal. Options: (a) follow the design (critical, blocking); (b) follow the blueprint (retain + "Ask operator", non-blocking); (c) a hybrid: block only the affected departure's state change, not the revision |
| 2. *Confirmation required*: **the admin has asked the operator** | No such state. The settled decision is pure automated aggregation with no outreach | **OPEN-8 (R8)**: this implies operator outreach. A new `source_presence`/workflow state (CONFIRMATION_REQUESTED) would be needed. You need to say whether outreach is now in scope |
| 3. *Confirmed cancelled*: only with attached evidence; "admins cannot jump to cancelled by inference" | CANCELLED with explicit source evidence: ALIGNED. Admin-attached evidence needs an ADMIN evidence row with an attachment (note or screenshot) | ADAPT (evidence attachments). The rules on what counts as evidence are DESIGN open question 5 (**OPEN-9 (R9)**) |
| (none) | FULL_REPLACEMENT → **WITHDRAWN_BY_SOURCE, hidden automatically** (your v3.1 correction #3) | **OPEN-10 (R10)**: the design says the public keeps seeing "Ask operator · not in latest brochure" until cancellation is confirmed with evidence, so it never auto-withdraws even on a full replacement. That conflicts with your correction #3 |
| Revision diff: a missing date shows "Confirmation required", never "cancelled" | Change-set REMOVE op | ALIGNED on wording, once OPEN-7 (R7)/8 are decided |

## 4. Studio fact states and the first-3 rule (DESIGN §6) vs `evidence_kind`, PROBATION, `review_item`
| Design | Blueprint | Status |
|---|---|---|
| ✓ Source-confirmed | `field_evidence.status=ACCEPTED`, tier A/B, binding verified | ALIGNED |
| ✎ Admin-corrected (original kept + note) | `field_override` + an ADMIN evidence row; the original evidence row stays (immutable) | ALIGNED |
| ≈ Unconfirmed (shown as ≈, never ranked) | No equivalent | **OPEN-1 (R1)** (as above): add status `ACCEPTED_UNCONFIRMED`, used for source-hedged values |
| ⊘ Withheld | WITHHELD | ALIGNED |
| ✕ Rejected (for example an OCR misread; kept in audit) | REJECTED | ALIGNED |
| Evidence actions: Keep unconfirmed / Correct / Withhold / Reject. "Confirm unavailable when the source says Tentative" | Review resolutions: accept / edit / withhold / dismiss / … | ADAPT: add *keep-unconfirmed*; disable *accept-as-confirmed* when `source_qualifier` = TENTATIVE |
| Checks list ("same table row", "occupancy off-page") | Binding verification. A header on another page fails binding | **OPEN-11 (R11)** (minor): the design treats an off-page occupancy header as a *warning*. Should a header on another page **within the same segment** bind, with a cap? |
| Critical gate **blocks publishing, no override**; warnings publish with a note | Unit-level: a critical failure withholds **that unit**, and the package still publishes (only package-core criticals hold the package) | **OPEN-12 (R12)**: the scope of "blocked". Proposal: "Publishing blocked" applies to the scope of the failing gate (unit or package). There is never a force-publish; admins resolve by Correct or Withhold. Under that proposal the blueprint already has no override path, so the remaining question is only scope |
| First 3 packages from a new source need review (cards: reviewed / in review / waiting) | PROBATION, `probation_remaining=3` | ALIGNED. ADAPT: packages 4+ from that source **wait** during probation and re-enter the decision engine automatically when the source flips to ON |

## 5. Other gaps found while reading the design
- **Compare panel and "Compare · N"** (header and mobile tab) are in the design, but compare is **P1** in the blueprint roadmap. **OPEN-13 (R13)**: move compare into M4?
- **"Saved" mobile tab**: saved packages are PRD **P2**, and there are no accounts. **OPEN-14 (R14)**: drop the tab for launch, or use device-local storage?
- **Tour gallery ("View 18 photos")**: blueprint policy is licensed destination imagery only, with no brochure photos. Per-tour galleries need a sourcing plan (place-based images from `image_asset`). **OPEN-15 (R15)** (also DESIGN open question 1).
- **Bengali tour titles** (en + bn titles on tour pages): ADAPT. Add package name to the launch translation scope (machine translation + invariant check).
- **User-changeable comparison basis** (DESIGN open question 4): ADAPT on the API side (`basis` parameter). The UI control is beyond MVP until designed.
- **Default basis "GST included · travel from Kolkata"**: brochures often say "GST extra" and "train fare extra", so under this default many tours may fall into the `≠` lane. M0 measures the lane distribution on the golden set. **OPEN-16 (R16)**: confirm the default basis after seeing that data.
- **New pages and data in the design**: "Leaving soon" and "How we check" pages; destination "When groups go" chart (departure counts per month); operator "Where our information comes from" source table and "since" year. ADAPT: add these routes and API fields to the M4 scope.
- Copy, layout, tokens, typography, trust footer, ad placement, a11y: **design wins**, and the blueprint has no conflicts.

The OPEN items are listed in `docs/decisions.md` as **R1–R16** for you to decide. None of them blocks M0, which is backend-only. They must be resolved before M3 (Studio) and M4 (public site) start.


## Added 2026-11-28 (product owner)
- **Operators** in the desktop navigation and mobile tab bar, with a new list page `/operators`. This adds to the navigation in DESIGN §4.9; the design has no screen for the list.
- **Google rating** on the operator page (blueprint amendment A8): Google's own component, with Google's styling and attribution inside a TripScout heading. The design has no rating element. It loads Google scripts in the visitor's browser, so the privacy notice and consent work must cover it.
- **Dates on request** (blueprint A11): a new page, card and operator-page section that the design does not have (the navigation item was removed 2026-11-29 by the owner; the search page links to it). They reuse the card style and the "ask" chip.
- **Google rating on the operator list** (2026-11-28): the same component, rating and count only, on each card.
- **Price wording and back navigation** (2026-11-29, product owner): "double shared room" replaces "twin room", with the triple-room price on its own line; "back" on a tour returns to the page it was opened from, and operator and destination pages have a back button to their lists.
- **Operator list sort and filter** (2026-11-29, product owner): by destination and month; sort by name, next departure or tour count. No sort by Google rating: it was tried the same day and removed by the owner, as it needs a costlier Google service.

## Stories section (2026-12-14)
The owner asked for a blog ("Stories"). `design/DESIGN.md` has no such screen: the header/footer link and the article layout were added with existing tokens. No data-model or decision-rule change.
