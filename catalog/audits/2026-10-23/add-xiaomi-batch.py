"""Add exact Xiaomi regional SKUs only when certified identity and chipset agree."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("phones-2018-curated.tsv", "Xiaomi 14T Pro", {"2407FPN8EG", "2407FPN8ER", "A402XM"}, "MediaTek Dimensity 9300+", 2024,
     "https://www.mi.com/jp/product/xiaomi-14t-pro/specs/ | https://www.mi.com/tw/product/xiaomi-14t-pro/specs/"),
    ("phones-2018-curated.tsv", "Xiaomi 15 Ultra", {"25010PN30C", "25010PN30G", "25010PN30I"}, "Qualcomm Snapdragon 8 Elite", 2025,
     "https://www.mi.com/de/product/xiaomi-15-ultra/specs/"),
    ("tablets-2018-curated.tsv", "Xiaomi Pad 7", {"2410CRP4CC", "2410CRP4CG", "2410CRP4CI"}, "Qualcomm Snapdragon 7+ Gen 3", 2024,
     "https://www.mi.com/ae-en/product/xiaomi-pad-7/specs/"),
    ("tablets-2018-curated.tsv", "Xiaomi Pad 7 Pro", {"24091RPADC", "24091RPADG"}, "Qualcomm Snapdragon 8s Gen 3", 2024,
     "https://www.mi.com/se/product/xiaomi-pad-7-pro/specs/"),
]
for filename, name, models, soc, year, source in groups:
    path = ROOT / "catalog" / filename
    existing = {r["model"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
    matched = [r for r in rows if r["Retail Branding"] == "Xiaomi" and r["Marketing Name"] == name and r["Model"] in models]
    assert {r["Model"] for r in matched} == models, (name, models - {r["Model"] for r in matched})
    with path.open("a", encoding="utf-8", newline="") as f:
        for r in sorted(matched, key=lambda x: x["Model"]):
            if r["Model"] not in existing:
                f.write("\t".join(("Xiaomi", r["Model"], r["Device"], name, soc, str(year), source)) + "\n")
