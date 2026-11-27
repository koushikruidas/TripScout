# M0: Source Reconnaissance (2026-11-27)

A single, polite, read-only fetch of a few pages from each source. The goal was to find out **where** dates, prices and itineraries are published. Nothing has been extracted or published. Captured pages are in `fixtures/captures/` (gitignored) and listed in `fixtures/manifest.yaml`.

| Operator | Source | robots.txt | Where the facts are | Fit for M0 |
|---|---|---|---|---|
| Dolphin Travels | Drive folder `1kCS_EVyGnAyPurCXJsSSQJzda2ceNKof` | n/a (Drive API) | One PDF per tour, at least 15 files, "2026-27" season | **Primary.** Needs the Drive PoC (API key) |
| Kundu Special | `kunduspecial.co.in` (WordPress) | Allowed (only `/wp-admin/` blocked); has a sitemap | **`/date-of-journey/`** is a structured schedule: date · tour · route with nights · days · fare · rail/airfare inclusion · sightseeing charge. A "Seat Available" ticker with dates. The sampled tour page (`/tour/kashmir-vaishnodevi/`) says "No tour packages are currently available"; itineraries may be on other tour pages or missing | **High.** Departures and fares are in HTML text (tier A evidence is possible). Itinerary source still to be found |
| Darshan Travels and Tours | `darshantravelsandtours.com` (WordPress, travel-booking plugin) | Allowed; Yoast sitemap | `/trip/{slug}/`: overview, **day-wise itinerary in HTML**, a cancellation table in HTML. **No price or departure date in the static HTML**: the "Cost" tab and the "Date & Time" picker appear to be loaded by JavaScript or an enquiry form. 4+ listing pages | **Medium.** Itinerary and policies are good. Prices and dates need a check of the plugin's data or a rendered page (a capture question, not a crawler) |
| Kundu Tour & Travels (Siliguri, since 1968) | `kundutouristservice.com` (PHP) | No robots.txt | `tour.php?tour=N` lists packages by duration ("6 nights/7 days") with no dates or prices on the page sampled. Images uploaded in 2014–2017 | **Low/unclear.** Looks like customisable packages, not fixed-departure group tours. Only 1 of 15 pages sampled |

## Implications
1. **Kundu Special's Date of Journey page is the cleanest source found**, and it carries real signals for the price-basis rules: "Excluding Railfare", "Including Airfare" and an "S/Seeing" charge map straight onto `transport_fare_status` and an additional charge. Pricing basis and occupancy are **not stated** on that line, so under blueprint §6.3 these fares would be published as non-comparable (or `?` if R2 allows it). Rules or T&C pages may state the basis; still to check.
2. Darshan likely needs **two sources per package**: the itinerary from the trip page, and prices and dates from somewhere else (a brochure, or the plugin's date/price data). This tests `package_source` with several documents.
3. **Kundu Tour & Travels is in scope** (confirmed 2026-11-27). The one tour page sampled showed no dates or prices, so M0 still has to find where it publishes them (other tour or detail pages).
4. The website format is per operator, so a narrow capture per site (named URLs from the manifest, not a crawler) covers M0. The generic WebsiteAdapter stays gated until after M2, as planned.

## Open questions for the product owner
- **Q1 (resolved)**: Kundu Tour & Travels (kundutouristservice.com) is confirmed in scope. Bharat Tirtha Darshan is not needed for now.
- **Q2**: Darshan: do they also publish brochures (PDF or Drive) with dates and prices?
- **Q3**: The Drive PoC needs a **Google Cloud API key** with the Drive API enabled (restricted to the Drive API). Please create one and put it in `.env` as `GOOGLE_DRIVE_API_KEY=` (gitignored); don't paste it in chat.

**2026-11-27, product owner:** Darshan Travels and Tours is **left out** (itineraries only, no dates). Thrillophilia is not used: marketplace, and its copyright policy forbids reuse without written consent.
