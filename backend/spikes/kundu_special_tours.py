#!/usr/bin/env python3
"""M0 spike: parse captured Kundu Special tour pages and cross-check them with the Date of Journey page. No LLM.
Usage: python3 -I kundu_special_tours.py <captureDir>"""
import re, sys, html, glob, os, collections, datetime
TODAY = datetime.date(2026, 11, 27)
MONTHS = {m: i for i, m in enumerate("January February March April May June July August September October November December".split(), 1)}
def lines(path):
    t = open(path, encoding="utf-8", errors="ignore").read()
    t = re.sub(r"(?is)<(script|style|noscript|head)[^>]*>.*?</\1>", " ", t)
    t = html.unescape(re.sub(r"<[^>]+>", "\n", t))
    return [x for x in (re.sub(r"\s+", " ", y).strip() for y in t.split("\n")) if x]
def after(block, label):
    return block[block.index(label) + 1] if label in block else None
head = re.compile(r"^(.+?) (\d\d)-(\d\d)-(20\d\d)$")
tours = {}
for f in sorted(glob.glob(os.path.join(sys.argv[1], "tour--*.html"))):
    L = lines(f); slug = os.path.basename(f)[6:-5]
    starts = [i for i, x in enumerate(L) if head.match(x) and "Duration:" in L[i:i + 6]]
    deps = []
    for n, i in enumerate(starts):
        block = L[i:starts[n + 1] if n + 1 < len(starts) else len(L)]
        m = head.match(L[i])
        days = re.match(r"(\d+)", after(block, "Duration:") or "")
        fare = re.search(r"[\d,]+", after(block, "Fare:") or "")
        itin = ""
        if "Itinerary" in block:
            end = next((k for k, x in enumerate(block) if "TOUR ENDS" in x.upper()), len(block))
            itin = " ".join(block[block.index("Itinerary") + 1:end])
        deps.append(dict(date=datetime.date(int(m[4]), int(m[3]), int(m[2])), name=m[1], days=days and int(days[1]),
                         fare=fare and int(fare[0].replace(",", "")), desc=block[1], itin=itin))
    tours[slug] = deps
all_deps = [d for v in tours.values() for d in v]
print(f"tour pages {len(tours)}  with departures {sum(bool(v) for v in tours.values())}  departures {len(all_deps)}  upcoming {sum(d['date'] >= TODAY for d in all_deps)}")
print("missing:", {k: sum(not d[k] for d in all_deps) for k in ("days", "fare", "desc", "itin")})
for s, v in tours.items():
    if v:
        print(f"  {s:28} dates={len(v):2} fares={len({d['fare'] for d in v})} lengths={len({d['days'] for d in v})} routes={len({d['desc'] for d in v})} itineraries={len({d['itin'] for d in v})}")
# cross-check with the Date of Journey page
L = lines(os.path.join(sys.argv[1], "date-of-journey.html"))
h = re.compile(r"^(%s)-(20\d\d)-(\d\d)$" % "|".join(MONTHS))
doj = []
for i, x in enumerate(L):
    m = h.match(x)
    if m:
        blk = " | ".join(L[i + 1:i + 8])
        days, fare = re.search(r"Days: ?\|? ?(\d+)", blk), re.search(r"Fare: ?\|? ?([\d,]+)\.\d\d", blk)
        doj.append((datetime.date(int(m[2]), MONTHS[m[1]], int(m[3])), days and int(days[1]), fare and int(fare[1].replace(",", ""))))
page = collections.Counter((d["date"], d["days"], d["fare"]) for d in all_deps)
sched = collections.Counter(doj)
print(f"date-of-journey rows {sum(sched.values())}; same date+days+fare on a tour page {sum((sched & page).values())}")
print("only on schedule page:", sorted((str(a), b, c) for a, b, c in (sched - page))[:8])
print("only on tour pages:  ", sorted((str(a), b, c) for a, b, c in (page - sched))[:8])
