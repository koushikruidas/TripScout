# M0: Parsing PoC, batch-0 (6 Dolphin brochures, 2026-11-27)

Probe: `backend/spikes/PdfProbe.java` (PDFBox 3.0.3, JDK 23 with `--release 21`).

## Text layer
All 6: 2 pages, real text layer, no replacement/private-use characters, no Bengali. One image per page (the Arunachal one is the logo). **No OCR needed for batch-0**, so Tesseract is still unevaluated. Only the Arunachal pages were visually compared with the text.

## Layout
- Fares are one self-contained line each; "(PER PERSON)" is a heading above them, so pricing basis binds through the section heading.
- Itinerary is a 3-column table. Position-sorted extraction **mixes the Night Stay column into the Program text**. Column-aware extraction (TextPosition or Tabula) is required.

## Facts (counted from extracted text; not yet a verified golden set)
| Brochure | Days in table | Departure dates | Upcoming on 2026-11-27 | Fare lines |
|---|---|---|---|---|
| Arunachal | 12 | 9 | 3 | 5 |
| Dooars | 8 | 9 | 4 | 5 |
| East Sikkim | 8 | 9 | 2 | 2 |
| Gujarat + Diu | 16 | 6 | 4 | 5 |
| Kashmir SXR | 7 | 7 | 3 | 5 |
| Kashmir + Vaishnodevi | 13 | 7 | 3 | 5 |
| **Total** | | **47** | **19** | **27** |

## Findings that affect the rules
1. **No brochure states a duration** in days/nights. Only the numbered day table exists. Blueprint §6.1 makes duration CRITICAL and "as stated, never derived", so all 6 would be HOLD. → **D12**
2. **No brochure says "Adult".** Lines read "(Double Occupancy)"; child fares are labelled separately. Passenger type is CRITICAL with binding, so no adult fare would publish. → **D13**
3. **Most dates have no year** (`03-04`). Season "2026-27" is in each title. Years written explicitly elsewhere fit Apr–Dec → 2026, Jan–Mar → 2027. This is the blueprint's season-year rule and needs golden-set tests.
4. All fares are "+ Train/Airfare" and "GST Applicable": transport EXCLUDED, tax EXCLUDED. Under the design's default basis these are all `≠` (evidence for R16).
5. Kashmir SXR starts at Srinagar, not Kolkata (relevant to the "travel from Kolkata" basis).
6. Source noise to preserve, not fix: "Rs  .50000/-" (Gujarat), missing spaces, Gujarat day 12 "leave Diu" after a night listed at Somnath.
7. Sample is small: 47 dates and 27 fares cannot confirm a 99.5% precision target.
