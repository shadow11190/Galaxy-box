"""Append exact certified OnePlus phone/tablet variants with official chipset evidence."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("phones-2018-curated.tsv", "OnePlus 12", {"CPH2573", "CPH2581", "CPH2583"}, "Qualcomm Snapdragon 8 Gen 3", 2024, "https://www.oneplus.com/us/12"),
    ("phones-2018-curated.tsv", "OnePlus 13", {"CPH2649", "CPH2653", "CPH2655"}, "Qualcomm Snapdragon 8 Elite", 2025, "https://www.oneplus.com/us/13/specs"),
    ("phones-2018-curated.tsv", "OnePlus 13R", {"CPH2645", "CPH2647", "CPH2691"}, "Qualcomm Snapdragon 8 Gen 3", 2025, "https://www.oneplus.com/uk/13r/specs"),
    ("tablets-2018-curated.tsv", "OnePlus Pad", {"OPD2203"}, "MediaTek Dimensity 9000", 2023, "https://www.oneplus.com/ae/oneplus-pad/specs"),
    ("tablets-2018-curated.tsv", "Oneplus Pad2", {"OPD2403"}, "Qualcomm Snapdragon 8 Gen 3", 2024, "https://www.oneplus.com/cl/oneplus-pad-2/specs"),
    ("tablets-2018-curated.tsv", "Pad 3", {"OPD2415"}, "Qualcomm Snapdragon 8 Elite", 2025, "https://www.oneplus.com/ca_en/oneplus-pad-3/specs"),
]
for filename, name, models, soc, year, source in groups:
    path = ROOT / "catalog" / filename
    existing = {r["model"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
    matched = [r for r in rows if r["Retail Branding"] == "OnePlus" and r["Marketing Name"] == name and r["Model"] in models]
    assert {r["Model"] for r in matched} == models, (name, models - {r["Model"] for r in matched})
    with path.open("a", encoding="utf-8", newline="") as f:
        for r in sorted(matched, key=lambda x: x["Model"]):
            if r["Model"] not in existing:
                f.write("\t".join(("OnePlus", r["Model"], r["Device"], name, soc, str(year), source)) + "\n")
