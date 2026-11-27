# M0: Kundu Special (captured 2026-11-27)

Captured once, 3 s apart, into `fixtures/captures/kundu-special/` (git-ignored): `/tours/`, the 29 linked `/tour/*` pages, `/date-of-journey/`, `/rules-and-regulations/`. robots.txt allows these. Parser spike: `backend/spikes/kundu_special_tours.py` (no LLM).

## Facts
- 16 of 29 tour pages list departures: 49 departures, 47 upcoming. Every one has date, length, fare, route text and a day-wise itinerary in HTML.
- Cross-check: 47 of 58 Date of Journey rows match a tour-page departure on date, length and fare. 11 appear only on the schedule page; 2 tour-page entries (Feb 2026, past) only on tour pages.
- Within one tour page, departures can differ in **fare** (lakshadweep, madhya-pradesh, rajasthan), **length** (lakshadweep, tamilnadu), **route text** and **itinerary**.
- Pages include international tours (Bhutan, Nepal, Sri Lanka), outside the initial domestic scope.
- This corrects the earlier recon: the one tour page sampled then happened to be empty.

## Price basis (rules page; supersedes "no basis stated")
- "We are unable to provide Confirm Booking to solo guests as all the rooms are Twin sharing. On payment of additional room charges one solo guest just may have confirm booking."
- "Booking amount per person Rs.5000.00". Triple-room occupants get a discount of unstated amount.
- Child 5 to <12: 15% discount without bed. Child 3 to <5: 50% without bed. Under 3: flat charge by tour length.
- "GST @ 5% will be applicable as per Act". Rail and air fare excluded "except some tours" (each departure line says which).
- The rules **never state literally** "tour price is per person on twin sharing". Treating it so is an interpretation → product-owner decision. Child prices would not be computed from the percentages either way.

## What the importer needs that the code doesn't have yet
1. Website source type and a parser for named pages (no general crawler).
2. Departure-level fares, and departures with differing length or itinerary (variants).
3. Operator-level policy records with their own evidence.
4. A second-source check (tour page vs schedule page): disagreement → review.

**2026-11-27:** product owner verified departure dates and fares for Andaman, Kerala and Rajasthan (15 days) against the live site; source approved from probation.
