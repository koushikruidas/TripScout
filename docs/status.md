# Build status (2026-11-27)

The product owner approved building before M0's exit criteria are met. **M0 is still open** (needs 30+ brochures from 3+ operators and a verified golden set).

## Working (verified on the 6 Dolphin brochures)
Drive or file ingest by explicit file → PDFBox text → LLM extraction → deterministic normalisation, evidence and binding checks → probation or auto-publish → PostgreSQL → `GET /search`, `GET /packages/{slug}`.
Live run: 6/6 ingested, 19 upcoming departures, 5 itineraries complete, East Sikkim 6/8 days. Same file again → NO_CHANGE. `./mvnw verify`: 14 tests pass.

## Revisions and nightly check (added)
Server job at **02:00 IST** (`tripscout.check.cron`, ShedLock), or `--command=check-sources`. Compares Drive checksums; only changed files are downloaded and sent to the model. Same file changed → new dates added, missing upcoming dates hidden (`WITHDRAWN_BY_SOURCE`), price change ≤20% applied, larger one withholds the fare, >50% of dates vanishing holds the whole revision. New and missing files only raise review items. Published tours from a source still on probation are not changed.
Hiding missing dates follows the blueprint; the design disagrees (R10, still open).

## Not built yet (differences from blueprint §15)
- Duplicate matching across *different* files: a second file for an existing tour is held. Coverage is only FULL_REPLACEMENT (same Drive file) or UNKNOWN; supplementary/partial statements aren't detected.
- Review items can be listed and resolved by command only (no screen or login-protected API). Withheld departures can't be released by an admin yet.
- Job queue, leases, DEAD state. Ingestion is synchronous; a failed file is retried at the next nightly check, with no attempt limit.
- Admin API and authentication (local CLI commands instead); listing or resolving review items; rollback.
- `llm_usage`, `config_setting`, `change_set`, `field_override`, translations tables; object storage (local `data/` folder).
- OCR; positional/table-aware text. Evidence stores page and quote, not surrounding context or row/column headers.
- Departure binding assumes one package per document. Tax and transport status come from page/line phrases without their own evidence rows. Inclusions and exclusions are checked for presence only.
- Website adapter, Bengali content, frontend (M3/M4; design in `design/`).

## Implementation choices to confirm
- Data access uses Spring `JdbcClient`, not JPA.
- Spring Boot **3.5.16**, following the settled "Spring Boot 3". Check 3.5's support status before launch and decide whether to move to 4.x.
- Local JDK is a 2024 early-access build (23-valhalla). Use a released JDK 21 for production.

## Findings for later
- **Rest of the Dolphin folder (9 files, held-out test).** Published in the dev DB: Jyotirlingam (Maharashtra & Goa), Himachal, Guwahati–Shillong–Kaziranga. Passed in a throwaway DB from local copies but not yet ingested via Drive: Ayodhya–Varanasi, Karnataka. Held correctly: Andaman Delux and Premium ("Any Day" departures, not fixed-departure), Amarnath (all dates past). Held correctly: Hyderabad–Vizag (rule A4 now reads its title-line dates; all three are past).
- Fixes the held-out files forced: season taken from the file name, unpadded day numbers, 15 more places, all title places searchable.
- Jyotirlingam prints "08-02-2026" inside a 2026-27 season (probably a typo for 2027); withheld, not corrected.
- Google temporarily blocked automated Drive downloads on 2026-11-27 after repeated testing. Requests are now spaced 3 s apart.
- Kundu Special schedule page (captured copy): 58 departures, 16 tours, date + days + fare parse without an LLM; 8 rows state no rail/air inclusion. **No "per person" or occupancy statement**, so current rules would publish none of its fares (see R2).
- Dolphin phone numbers include a compound form ("033-2227-8968/0412") that needs splitting rules before click-to-call.
- Prompt v0 let the model reword itinerary text; the verbatim check rejected it. Prompt v1 requires verbatim copying.

## Kundu Special importer (added 2026-11-27)
`--command=import-kundu-special [--from=fixtures/captures/kundu-special]`; no LLM. Once its source exists, the nightly check re-reads the live site (about 30 requests, 3 s apart). One listing per tour page, length and route; a fare per date (amendment A5); the Date of Journey page is the second check.
Captured copy: 58 upcoming departures, all matching the schedule page. Listings wait in PROBATION for approval (`--command=approve --slug=...`). Held: Lakshadweep 6-day (page states both 6 and 7 days), Trimbakeshwar (no known destination), Nepal and Bhutan (international). Itineraries that don't run 1..N for the stated length are not shown.
Not done: child-charge wording isn't exposed in the API; the live fetch path hasn't been run (only captured pages); `reprocess` is PDF-only.

## Discover India Tourism (added 2026-11-27)
`--command=import-discover-india [--from=<pdf>]`; no LLM. One PDF, many tours, read by page position (amendment A6 for years). 22 tours: 14 awaiting probation approval; 6 held (Vizag-Araku: "5/6 days"; Bhutan, Nepal: international; Two Dham, Gangotri-Yamunotri, Leh: no upcoming dates); 2 skipped (Andaman, Sundarban: not fixed-date). GST not stated, so these fares aren't comparable. No day-by-day itinerary. Dates withheld in Goa, Mumbai, Gujarat, Arunachal where the printed years contradict each other. The PDF address contains "2026-27" and will need updating next season.
- 2026-11-27: Discover India source approved by the product owner (Goa, Kerala, Kashmir-Vaishnodevi); 14 tours published.

## Public website (M4 started early, 2026-11-27, at the product owner's request, before the M3 admin)
`./run-local.sh` → http://127.0.0.1:3000/en (and /bn). Pages: home, search, tour, destinations, destination, operator, how-we-check. Next.js 16, Tailwind 3 with the design preset, next-intl.

**Provisional choices made without a decision (please confirm; see design-blueprint-mapping):**
- R16: comparison basis is "adult · twin room · GST extra · train/air fare extra" (`web/src/lib/price.ts`), not the design's default.
- R3: tours without a published price get their own lane. R13/R14: no Compare panel or Saved tab. R6: no POSTPONED chip.
- No WhatsApp button (no verified WhatsApp number). No "browse by style" (no category data). Photos: 13 AI-generated images, labelled (docs/image-credits.md); other places have plain slots.
- shadcn/ui not used; the design's own primitives are.
- Footer keeps the design's wording "participating operators", although no operator has agreed to participate. Needs a decision before launch.
- Bengali strings are machine-written and unreviewed; tour names and brochure text stay in English.
- The site is set to `noindex`. Not done: SEO metadata/sitemap/structured data, ISR for lists, contact-click tracking, report/takedown and legal pages, consent, frontend tests.

## Bengali content (added 2026-11-27)
Tour names, itineraries, night stays, inclusions, exclusions and operator names are translated by Claude (`--command=translate`; also after the nightly check) and stored in `translation`, keyed by source text. A translation that loses or changes a number is not used (English shown instead). Place names are hand-entered Bengali aliases. Dates and prices are formatted from data. Bengali pages say the text was translated automatically. **Not reviewed by a Bengali reader.** Uses the local Claude CLI, like extraction.
