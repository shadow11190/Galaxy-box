"""Curate certified POCO F-series and Pad variants with manufacturer specifications."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("phones-2018-curated.tsv", "POCO F6", {"24069PC21G", "24069PC21I"}, "Qualcomm Snapdragon 8s Gen 3", 2024, "https://www.mi.com/global/support/faq/details/KA-165333/"),
    ("phones-2018-curated.tsv", "POCO F6 Pro", {"23113RKC6G"}, "Qualcomm Snapdragon 8 Gen 2", 2024, "https://www.mi.com/es/product/poco-f6-pro/specs/"),
    ("phones-2018-curated.tsv", "Poco F7 Pro", {"24117RK2CG"}, "Qualcomm Snapdragon 8 Gen 3", 2025, "https://www.mi.com/co/product/poco-f7-pro/"),
    ("phones-2018-curated.tsv", "Poco F7 Ultra", {"24122RKC7G"}, "Qualcomm Snapdragon 8 Elite", 2025, "https://www.mi.com/uk/product/poco-f7-ultra/specs/"),
    ("tablets-2018-curated.tsv", "POCO Pad", {"2405CPCFBG"}, "Qualcomm Snapdragon 7s Gen 2", 2024, "https://www.mi.com/uk/product/poco-pad/specs/"),
]
for filename, name, models, soc, year, source in groups:
    path = ROOT / "catalog" / filename
    existing = {r["model"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
    matched = [r for r in rows if r["Retail Branding"] == "POCO" and r["Marketing Name"] == name and r["Model"] in models]
    assert {r["Model"] for r in matched} == models, (name, models - {r["Model"] for r in matched})
    with path.open("a", encoding="utf-8", newline="") as f:
        for r in sorted(matched, key=lambda x: x["Model"]):
            if r["Model"] not in existing:
                f.write("\t".join(("POCO", r["Model"], r["Device"], name, soc, str(year), source)) + "\n")
