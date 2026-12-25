"""Append only exact Google/Samsung matches reviewed in this audit."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
google_rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))

groups = [
    ("phones-2018-curated.tsv", "Galaxy A55 5G", {"SM-A5560", "SM-A556B", "SM-A556E"}, "Samsung Exynos 1480", 2024,
     "https://images.samsung.com/is/content/samsung/assets/global/ir/docs/2024_4Q_Interim_Report.pdf"),
    ("phones-2018-curated.tsv", "Galaxy S25", {"SM-S9310", "SM-S931B", "SM-S931N", "SM-S931Q", "SM-S931U", "SM-S931U1", "SM-S931W", "SM-S931Z"}, "Qualcomm Snapdragon 8 Elite", 2025,
     "https://images.samsung.com/is/content/samsung/assets/us/business/mobile/phones/galaxy-s25/10102025/S25_Series_B2B_spec_sheet_update_c.pdf"),
    ("phones-2018-curated.tsv", "Galaxy S25+", {"SM-S9360", "SM-S936B", "SM-S936N", "SM-S936U", "SM-S936U1", "SM-S936W"}, "Qualcomm Snapdragon 8 Elite", 2025,
     "https://images.samsung.com/is/content/samsung/assets/us/business/mobile/phones/galaxy-s25/10102025/S25_Series_B2B_spec_sheet_update_c.pdf"),
    ("phones-2018-curated.tsv", "Galaxy S25 Ultra", {"SM-S9380", "SM-S938B", "SM-S938N", "SM-S938Q", "SM-S938U", "SM-S938U1", "SM-S938W", "SM-S938Z"}, "Qualcomm Snapdragon 8 Elite", 2025,
     "https://images.samsung.com/is/content/samsung/assets/us/business/mobile/phones/galaxy-s25/10102025/S25_Series_B2B_spec_sheet_update_c.pdf"),
    ("tablets-2018-curated.tsv", "Galaxy Tab S10 FE", {"SM-X520"}, "Samsung Exynos 1580", 2025,
     "https://www.samsung.com/us/support/answer/ANS10005059/"),
    ("tablets-2018-curated.tsv", "Galaxy Tab S10 FE 5G", {"SM-X526B", "SM-X526C", "SM-X526E", "SM-X526N", "SM-X528U"}, "Samsung Exynos 1580", 2025,
     "https://www.samsung.com/us/support/answer/ANS10005059/"),
    ("tablets-2018-curated.tsv", "Galaxy Tab S10 FE+", {"SM-X620"}, "Samsung Exynos 1580", 2025,
     "https://www.samsung.com/us/support/answer/ANS10005059/"),
    ("tablets-2018-curated.tsv", "Galaxy Tab S10 FE+ 5G", {"SM-X626B", "SM-X626C", "SM-X626N"}, "Samsung Exynos 1580", 2025,
     "https://www.samsung.com/us/support/answer/ANS10005059/"),
]

for filename, name, models, soc, year, source in groups:
    path = ROOT / "catalog" / filename
    existing = {r["model"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
    matched = [r for r in google_rows if r["Retail Branding"] == "Samsung" and r["Marketing Name"] == name and r["Model"] in models]
    assert {r["Model"] for r in matched} == models, (name, models - {r["Model"] for r in matched})
    with path.open("a", encoding="utf-8", newline="") as f:
        for r in sorted(matched, key=lambda x: x["Model"]):
            if r["Model"] not in existing:
                f.write("\t".join(("Samsung", r["Model"], r["Device"], name, soc, str(year), source)) + "\n")
