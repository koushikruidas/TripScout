# Build status (2026-11-27)

The product owner approved building before M0's exit criteria are met. **M0 is still open** (needs 30+ brochures from 3+ operators and a verified golden set).

## Working (verified on the 6 Dolphin brochures)
Drive or file ingest by explicit file → PDFBox text → LLM extraction → deterministic normalisation, evidence and binding checks → probation or auto-publish → PostgreSQL → `GET /search`, `GET /packages/{slug}`.
Live run: 6/6 ingested, 19 upcoming departures, 5 itineraries complete, East Sikkim 6/8 days. Same file again → NO_CHANGE. `./gradlew build` (Gradle since 2026-11-28, previously Maven): 14 tests passed at the time.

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
- Search engines may list the site since 2026-12-08 (robots.txt, sitemap, canonical and language links). Not done: structured data, ISR for lists, contact-click tracking, report/takedown and legal pages, consent, frontend tests.

## Bengali content (added 2026-11-27)
Tour names, itineraries, night stays, inclusions, exclusions and operator names are translated by Claude (`--command=translate`; also after the nightly check) and stored in `translation`, keyed by source text. A translation that loses or changes a number is not used (English shown instead). Place names are hand-entered Bengali aliases. Dates and prices are formatted from data. Bengali pages say the text was translated automatically. **Not reviewed by a Bengali reader.** Uses the local Claude CLI, like extraction. All tour text was re-translated on 2026-12-08 with everyday-wording rules (`translation-prompt.txt`); the previous text is in `data/translation-before-2026-12-08.sql` (local, not in git). Still not reviewed by a Bengali reader.

## Ananya Special (added 2026-11-27) and operator search
`--command=import-ananya-special [--from=fixtures/captures/ananya-special]`; no LLM; nightly once approved. 5 domestic tours (10 departures, Dec 2026 - Jan 2027) await probation approval; only one has a day-wise itinerary; Nepal held. Their 2027 programme was not yet published.
Other candidates: **Bholanath Tour & Travels** (many 2027 Kolkata departures, per-person triple/double; long, varying marketing pages; needs its own importer). **Sumi Travels** (site did not respond). **Tour Times** (appears South India based). **Simana Chharia** (no price basis, stale page). Thrillophilia and Darshan excluded earlier.

## Operators menu and Google ratings (added 2026-11-28)
`/operators` lists operators with published tours; each links to its tours. The operator page shows Google's Places UI Kit component (amendment A8). Needs `GOOGLE_MAPS_BROWSER_KEY` in `.env` (website-restricted; use a separate key per environment) and a place ID per operator (`--command=set-google-place --operator=<slug> --place-id=<id>`). Set for all four; Dolphin = Sashi Bhushan Dey Street office (owner's choice). `GOOGLE_PLACES_API_KEY` is only for looking up place IDs by hand and is not used by the app. Not done: privacy notice and consent for Google scripts, daily quota in Google Cloud (owner).

## Sweet Happy Journey and the rating threshold (added 2026-11-28)
Owner's onboarding rule: operators whose Google listing has more than 300 ratings and a rating above 3. Checked live with Places Text Search (773 businesses seen, 70 passed, not all tour operators); ratings and counts were not saved. 53 websites scanned automatically; script-rendered sites read as empty and are **unverified**, not rejected.
Onboarded: **Sweet Happy Journey** (`--command=import-sweet-happy [--from=fixtures/captures/sweet-happy-journey]`, no LLM, nightly once registered). 31 tours, 97 upcoming departures, approved by the product owner and published, with Bengali; Bhutan and Nepal held. Listing = Jadavpur office (owner confirmed). Twin/triple per head, GST and train fare excluded, inclusions/exclusions shown. No day-by-day itinerary (they publish night stays only). Season comes from the brochure file name `..._2026_27_...` linked on the home page. Live fetch path not yet run.
Threshold now: rating above 3.8, at least 300 ratings (62 candidates besides those listed). Discover India Tourism and Ananya Special do not pass and were unlisted on the owner's instruction (`--command=unlist-operator`; tours UNPUBLISHED, sources OFF). 69 of 775 businesses passed, not all tour operators.
Candidates not onboarded: Go Everywhere, Smiles Per Miles, TravelLive (mostly international); Himalayan Yatra (no room basis stated, see R2); Adorable Vacation (dates seen were past).
**Open:** Discover India Tourism (published) does not meet the threshold; Ananya Special did not appear among those that passed. 

## Jatrik Travel Agency (added 2026-11-28)
`--command=import-jatrik [--from=fixtures/captures/jatrik-travel]`; no LLM; nightly once registered. 12 domestic tours, approved by the product owner and published, with Bengali; international ones held. Twin/triple and two child fares; GST and train/air fare excluded; day-wise itinerary complete on 10, partial on Rajasthan (16 days listed for a 15-day tour), none on Dooars. No inclusions list on their pages. Live fetch path not yet run; Google place ID set.
Of the top-ranked candidates, only Jatrik was ready. Next candidates to examine: Himalayan Yatra (dated departures, no room basis: R2), Wonder Vision (domestic pages not checked).

## Wider search for more operators (2026-11-28)
52 qualifying sites crawled (sitemaps, up to 45 pages each, year-less dates accepted for screening). No further domestic operator is ready: Adorable Vacation's pages mix past and undated departures; Himalayan Yatra gives no room basis. International group tours with dates exist on TravelLive (also prices and itineraries), Smiles Per Miles and Go Everywhere (no prices seen). Owner: domestic only for now; international later.

## Toward ten operators (2026-11-28; waiting on owner)
4 listed. **Samrat Travels** (Chinsurah; passes threshold): about 25 domestic tours with dates, days and fares on the site; leaflet images state April 2026 to March 2027; train fare excluded, GST 4%; fare basis not stated as per person (needs a rule like A5); no day-wise itinerary. **Himalayan Yatra** passes; per person, no room type. **Discover India** importer ready but has 100–199 ratings. Bholanath and Ananya have under 50. Soul of Trip and Adorable pass but their dates are mostly past or unclear. samrattravels.co.in has not been imported.

## Samrat Travels and Himalayan Yatra (added 2026-11-28; approved by the product owner and published)
`--command=import-samrat` / `import-himalayan-yatra` (`[--from=fixtures/captures/...]`); no LLM; nightly once registered. Samrat: 26 domestic tours (A9 fare rule: per person, twin sharing; GST and train fare extra; no day-wise itinerary); Bhutan and Nepal held. Himalayan Yatra: 3 tours, 4 departures, complete itineraries; start Guwahati (in the name); two of them state no GST position; Pongal tour from Chennai and Kailash tours left out. Google place IDs set (website match). Live fetch paths not yet run.

## Wonder Vision (added 2026-11-28; awaiting probation approval)
Missed by the automated screening, which did not recognise "Starts from: dd/mm/yyyy"; found from the owner's link. `--command=import-wonder-vision [--from=fixtures/captures/wonder-vision]`. Only 2 of 15 India pages state a date and price (Kashmir 27/03/2027, Ladakh 30/05/2027). Not listed: A 2 Z Trip (customised holidays, no dates), Smiles Per Miles domestic page (titles only), Roy Tour and Travels (Facebook only). Google place ID set (website match). Names show start and end towns and travel to/from them is marked extra (A10); only the quick itinerary is used. Approved.

## Dates on request (added 2026-11-28, amendment A11)
Page `/on-request`, nav item, section on the operator page. Wonder Vision approved and published: 2 dated, 13 undated tours (Gujarat start corrected to Ahmedabad, A12; Rajasthan's earlier hold was a parser bug, fixed). Not covered by automated tests. A 2 Z Trip: owner said leave it.

## Ratings on the operator list (added 2026-11-28)
Each card shows Google's component with rating and count. Every card viewed is one billed Places UI Kit request, on top of the operator page.

## Rocky Tour & Travels and the last re-check (2026-11-29)
`--command=import-rocky [--from=fixtures/captures/rocky-tour]`; 18 domestic tours, approved by the product owner and published (2026-11-29); international and Lakshadweep (title and length disagree) held. Twin/triple and child fares; GST extra per their terms; train fare UNKNOWN (terms unclear); no itineraries. Only dates from the first one written with a year are used. Google place ID set (website match). Not listable: Travel Chhuti Chhuti and Adorable Vacation (dates passed), Soul of Trip (2026 dates passed), Bengal Tour Plans (per-city enquiry packages, not group tours).

## 2026-11-29: gaps filled, India-wide operators, international tours
- Gaps (checked in a browser): Jatrik "Package Includes/Excludes" and "1st Date" itineraries; Rocky inclusions/exclusions from terms and its "Tour Programme" tables. Not published by operators: itineraries for Sweet Happy, Samrat and Rocky domestic ("Itinerary Coming Soon"); prices on Wonder Vision's undated pages.
- UI shows unknown GST / travel fare as extra (owner's rule; stored values unchanged).
- New, awaiting approval: Kinghills Travels (Hyderabad; `import-kinghills`) and Southern Travels (`import-southern`). Departure town is in the tour name. Southern's Google listing not set (many offices). Ajay Modi excluded: terms forbid reproduction.
- International (owner): foreign places added (V18); listed operators' international tours published where their source is already approved. Rocky and most Jatrik/Wonder Vision ones have no price. Southern's other international layout not read. Pictures for 21 foreign places added.
- Home page still says "Group tours from Kolkata" (open).
- Domestic and international tours shown apart (home, destinations, find tours via `scope`, operator and on-request pages). V19 drops the bare "kailash" alias.
- Kinghills and Southern Travels approved and published (2026-11-29). Pictures added for their seven new places.

## Deployment (live since 2026-12-07)
https://tripscout.co.in runs on BunnyCal's VM, public (owner; no password), open to search engines since 2026-12-08. Push to `main` deploys (GitHub environment `TripScout_Production`, public Docker Hub images). BunnyCal's Caddy reaches the website over the `edge` network; that change is applied on the VM but **not yet committed in BunnyCal-api**. Production database loaded from local on 2026-12-07 (216 published tours) and is now the master. Runbook: `docs/deployment.md`.
Analytics (2026-12-09): Google Analytics 4 (`GA_MEASUREMENT_ID`) and Microsoft Clarity (`CLARITY_PROJECT_ID`) load only when set. Owner's choice: they run for everyone, cookieless until a visitor accepts (Consent Mode v2 / Clarity consent signal); choice kept in the browser (`ts-consent`), changeable from the footer. `/privacy` page (EN/BN, Bengali unreviewed) has no contact details yet. Not live until both IDs are in the production `.env` secret.
Open: no Google Maps key in production (no rating blocks); nightly source check off (data last checked 2026-11-29); no database backup or monitoring; legal/privacy pages and consent missing.

## Stories (added 2026-12-14)
`/en/stories`, `/bn/stories`: one markdown file per language in `web/content/stories/<slug>/{en,bn}.md`, images in `web/public/stories/<slug>/`. Publishing is a commit to `main`; a future `published` date keeps a story hidden until that day. Destination links and tour cards come from the live listings. Link-preview images per language: `node scripts/story-og.mjs <slug>` in `web/` (writes `og-en.jpg`, `og-bn.jpg`). First story: Daringbadi–Gopalpur. Not in the approved design (nav link and layout are new; see design-blueprint-mapping).
Second story (2026-12-18, not yet committed): Kalimpong–Lava–Lolegaon, 5 days (`web/content/stories/kalimpong-lava-lolegaon-5-days-tour/`, 10 AI-generated pictures). The story renderer now also supports bullet lists, pipe tables and **bold**, and adds BreadcrumbList data. Budget figures are the owner's own planning estimate, copied as supplied (not operator prices). Kalimpong has no destination page, so the end links go to Darjeeling and West Bengal. Bengali text is the owner's draft.

Third story (2026-12-19, not yet committed): `kalimpong-lava-lolegaon-3-day-weekend-trip` (3-day long weekend, EN + BN text as supplied by the owner, 8 pictures, budget table for groups of 4 and 6, labelled as the owner's own estimate). Served at `/en|bn/stories/<slug>` like the other stories, not `/blog/...`.

Fourth story (2026-12-20, not yet committed): `dooars-winter-4-day-itinerary-from-kolkata` (EN + BN text as supplied by the owner, 8 pictures, budget table as a range per person, labelled indicative). Stories now accept an optional `keywords:` line in the header (comma-separated), used for the meta keywords tag and the article's structured data (`keywords`, `author`, `wordCount`, `dateModified`, `articleSection`); readers do not see it. The renderer also supports `### ` sub-headings. Facts about the Forest Department (closure dates, 90-day booking window) are the owner's text and have not been checked by me against the portal.

Fifth story (2026-12-21): `sittong-3-day-winter-trip-from-kolkata` (EN + BN, written by Claude from web sources, 8 pictures). Fares, homestay rates, orange season and the Tagore years are from travel websites and not verified with a local source; the budget is an indicative estimate. Sittong has no destination page, so the end links go to Darjeeling and West Bengal.
