#!/usr/bin/env python3
"""M0 spike: parse the captured Kundu Special 'Date of Journey' page without an LLM.
Usage: python3 -I kundu_special_schedule.py <captured.html>"""
import re, sys, html, json, collections
t = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
t = re.sub(r"(?is)<(script|style|noscript)[^>]*>.*?</\1>", " ", t)
t = html.unescape(re.sub(r"<[^>]+>", "\n", t))
lines = [re.sub(r"\s+", " ", x).strip() for x in t.split("\n")]
lines = [x for x in lines if x]
head = re.compile(r"^(January|February|March|April|May|June|July|August|September|October|November|December)-(20\d\d)-(\d\d)$")
starts = [i for i, x in enumerate(lines) if head.match(x)]
rows = []
for n, i in enumerate(starts):
    block = lines[i + 1: starts[n + 1] if n + 1 < len(starts) else i + 12]
    text = " | ".join(block)
    days, fare = re.search(r"Days:\s*(\d+)", text), re.search(r"Fare:\s*([\d,]+)\.\d\d", text)
    extra = re.search(r"S/Seeing:\s*([\d,]+)\.\d\d", text)
    basis = re.search(r"\((Including|Excluding)\s+(Rail\s*fare|Air\s*fare)\)", text, re.I)
    rows.append(dict(date=lines[i], name=block[0] if block else None, days=days and int(days[1]),
        fare=fare and int(fare[1].replace(",", "")), sightseeing=extra and int(extra[1].replace(",", "")),
        transport=basis and f"{basis[1].upper()} {basis[2].upper()}"))
print("rows", len(rows), "missing:", {k: sum(r[k] is None for r in rows) for k in rows[0]})
print("tours", len({r['name'] for r in rows}), "span", rows[0]["date"], "->", rows[-1]["date"])
print("transport", dict(collections.Counter(r["transport"] for r in rows)))
print("nonzero sightseeing", sum(bool(r["sightseeing"]) for r in rows))
print("page mentions per person/occupancy:", re.findall(r"(?i)per person|per head|occupancy|twin|GST[^\n]{0,20}", t)[:5])
for r in rows[:3]: print(json.dumps(r, ensure_ascii=False))
