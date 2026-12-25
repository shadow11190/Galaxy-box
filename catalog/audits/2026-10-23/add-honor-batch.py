"""Append certified HONOR Magic and Pad variants with HONOR chipset specs."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("phones-2018-curated.tsv", "HONOR Magic6 Pro", {"BVL-AN16", "BVL-N49"}, "Qualcomm Snapdragon 8 Gen 3", 2024, "https://www.honor.com/latam/phones/honor-magic6-pro/spec/"),
    ("phones-2018-curated.tsv", "HONOR Magic7 Pro", {"PTP-N49"}, "Qualcomm Snapdragon 8 Elite", 2025, "https://www.honor.com/mea/phones/honor-magic7-pro/spec/ | https://www.honor.com/content/dam/honor/de/shop/overview/honor-magic7-pro/honor-magic7-pro-pdf.pdf"),
    ("tablets-2018-curated.tsv", "HONOR Pad 9", {"HEY2-N09", "HEY2-W09"}, "Qualcomm Snapdragon 6 Gen 1", 2024, "https://www.honor.com/uk/tablets/honor-pad-9/spec/"),
]
for filename, name, models, soc, year, source in groups:
    path = ROOT / "catalog" / filename
    existing = {r["model"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
    matched = [r for r in rows if r["Retail Branding"] == "Honor" and r["Marketing Name"] == name and r["Model"] in models]
    assert {r["Model"] for r in matched} == models, (name, models - {r["Model"] for r in matched})
    with path.open("a", encoding="utf-8", newline="") as f:
        for r in sorted(matched, key=lambda x: x["Model"]):
            if r["Model"] not in existing:
                f.write("\t".join(("Honor", r["Model"], r["Device"], name, soc, str(year), source)) + "\n")
