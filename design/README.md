# TripScout design handoff (v3)

The final TripScout design, packaged so Claude Code (or any developer) can build from it.

## Using it with Claude Code

1. Unzip this folder into your repo as `design/`:
   ```
   your-repo/
     design/
       DESIGN.md
       tokens/
       screens/
   ```
2. Add the contents of `CLAUDE.md.snippet` to your repo's `CLAUDE.md` (create the file if it doesn't exist). Claude Code reads `CLAUDE.md` at the start of every session, so it will always follow the design.
3. Open each screen in a browser once (`screens/desktop/home.html` etc.) to see what you're building.
4. In Claude Code, ask for one screen at a time, for example:
   > Build the tour details page. Match `design/screens/desktop/tour.html` visually and follow `design/DESIGN.md` §4.7 for the departure selector. Use the tokens in `design/tokens/`.

## What's inside

| File | Purpose |
|---|---|
| `DESIGN.md` | The full spec: product rules, components, wording, states, screens, Studio rules. |
| `tokens/tokens.json` | Platform-neutral tokens (web, Android, iOS). |
| `tokens/tokens.css` | CSS variables and ready primitive classes. |
| `tokens/tailwind.preset.js` | Tailwind preset, if you use Tailwind. |
| `screens/desktop/*.html` | Home, search, tour, destination, operator. |
| `screens/mobile/*.html` | Mobile search, tour, and the Bengali contact sheet (390px wide). |
| `screens/studio/*.html` | Evidence inspector, package editor, revisions. |
| `screens/design-system.html` | The visual design-system sheet. |

The screens are **static references**: inline styles and sample data. They are not production code.
All operators, tours, prices, dates and counts are illustrative.
Photo slots show a "PHOTO · …" caption describing the intended shot; replace them with licensed photography.
