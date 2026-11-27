# M0: Extraction PoC v0, batch-0 (2026-11-27)

Code: `backend/spikes/extraction/` (prompt v0, schema v0, `run.sh`, `check.py`). Outputs: `fixtures/extractions/v0/` (gitignored).

**Provider for M0:** the local Claude Code CLI in headless mode (`claude -p --model claude-sonnet-5-5`), run from an empty directory with no tools, MCP servers, settings or session history, and schema-forced output. Input is the PDFBox text of both pages. No API key.

## Results (6 brochures)
| Check | Result |
|---|---|
| Runs succeeded | 6/6 |
| Departure dates / upcoming / fare lines | 47 / 19 / 27, matching the earlier regex-based count |
| Quotes found on the cited page (whitespace-normalised) | 98/98 |
| Date text and amount present in own quote | all |
| Time per brochure | 13–21 s |
| CLI-reported cost | $0.03–0.05 per brochure (about $0.25 total). An API-equivalent estimate; not billed per call on a subscription |

## Cross-check against page images (not a golden set)
All 6 PDFs were viewed as rendered pages and compared with the extraction: 47 departure dates, 27 fares and the night stays for 64 itinerary days showed no mismatch. Age bounds for "below 5yrs" still need code normalisation (above). **Limits:** the same model family did the extraction and the check, so errors can be shared; itinerary descriptions, inclusions, exclusions and policies weren't compared. **Update:** the product owner confirmed the Dolphin departure dates and fares as correct (47 dates, 27 fares; a small sample from one operator). Days and night stays aren't human-verified. This doesn't meet the M0 exit criterion (30+ brochures, 3+ operators).

## Not yet measured
- **Accuracy.** No verified golden set yet (`fixtures/golden/batch-0-review.md` awaits human review). Quote presence is not binding verification and not correctness.
- Binding (fare ↔ occupancy line and heading, date ↔ package), itinerary text, inclusions and exclusions.
- Repeat-run stability.

## Findings
- D13 originally missed East Sikkim (no child fares listed). Widened by amendment A3: all 17 occupancy fares now qualify.
- "below 5yrs" was returned as `age_max = 5`; under the inclusive convention (A2) it is 4. Age bounds must be normalised in code from the quote, not taken from the model.
- The itinerary table's column mixing wasn't an issue with unsorted PDFBox text, but day-to-night-stay pairing still needs the human check.

## Provider caveat
Using the CLI suits M0 experiments run by hand. It counts against the Claude plan's usage limits, its token figures include CLI overhead, and it isn't a dependable base for an unattended production worker. Before M2, decide on an API key (check Anthropic's current terms and pricing). The pipeline keeps the provider behind `LlmExtractionClient`, so this is a configuration and adapter change.
