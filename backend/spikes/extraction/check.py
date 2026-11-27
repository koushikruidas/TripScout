#!/usr/bin/env python3
"""M0 spike: deterministic checks on extraction output (quote presence, value-in-quote, D12/D13, season year).
Usage: python3 -I check.py <extractionDir>"""
import json, re, sys, glob, os, datetime
TODAY = datetime.date(2026, 11, 27)
norm = lambda x: re.sub(r"\s+", " ", x).strip()
tot = dict(departures=0, upcoming=0, fares=0, quotes=0, quotes_missing=0, value_mismatch=0, adult_by_rule=0)
for f in sorted(glob.glob(os.path.join(sys.argv[1], "*.result.json"))):
    slug = os.path.basename(f)[:-len(".result.json")]
    res = json.load(open(f, encoding="utf-8")); d = res["structured_output"]
    pages = {p: norm(open(os.path.join(sys.argv[1], f"{slug}-p{p}.txt"), encoding="utf-8").read()) for p in (1, 2)}
    issues = []
    def quote(label, q, page):
        tot["quotes"] += 1
        if not q or norm(q) not in pages.get(page, ""):
            tot["quotes_missing"] += 1; issues.append(f"quote not on page: {label}: {q!r}")
    for k in ("operator_name", "package_title", "season", "pricing_basis_heading"):
        if d[k]["value"] is not None: quote(k, d[k]["quote"], d[k]["page"])
    start = re.search(r"(20\d\d)\s*-\s*(\d\d)", d["season"]["value"] or d["package_title"]["value"] or "")
    dates = []
    for x in d["departures"]:
        tot["departures"] += 1; quote("departure " + x["raw"], x["quote"], x["page"])
        m = re.fullmatch(r"\s*(\d{1,2})-(\d{1,2})(?:-(\d{4}))?\s*", x["raw"])
        if not m or x["raw"].strip() not in x["quote"] or not (m[3] or start):
            tot["value_mismatch"] += 1; issues.append("date unresolved: " + x["raw"]); continue
        day, mon = int(m[1]), int(m[2])
        year = int(m[3]) if m[3] else int(start[1]) + (1 if mon <= 3 else 0)   # season rule: Apr-Dec / Jan-Mar
        dates.append(datetime.date(year, mon, day))
    up = [x for x in dates if x >= TODAY]; tot["upcoming"] += len(up)
    heading = (d["pricing_basis_heading"]["quote"] or "").upper()
    for x in d["fares"]:
        tot["fares"] += 1; quote(f"fare {x['amount_inr']}", x["quote"], x["page"])
        if str(x["amount_inr"]) not in re.sub(r"[,\s.]", "", x["quote"]):
            tot["value_mismatch"] += 1; issues.append(f"amount not in quote: {x['amount_inr']}")
        if x["passenger_type"] == "UNSTATED" and not re.search(r"(?i)child|kid|infant|yrs", x["quote"]) and "PER PERSON" in heading and x["occupancy"] in ("SINGLE", "DOUBLE", "TRIPLE"):
            tot["adult_by_rule"] += 1
    days = [x["day"] for x in d["itinerary"]]
    complete = bool(days) and days == list(range(1, len(days) + 1))
    duration = d["stated_days"] or (len(days) if complete else None)
    adult2 = [x["amount_inr"] for x in d["fares"] if x["occupancy"] == "DOUBLE" and x["passenger_type"] != "CHILD"]
    print(f"{slug:22} days={duration} ({'stated' if d['stated_days'] else 'from table'}) dates={len(dates)} upcoming={len(up)} fares={len(d['fares'])} adultDouble={adult2} cost={res['total_cost_usd']:.3f} sec={res['duration_ms']/1000:.0f}")
    for i in issues: print("    !", i)
print(tot)
