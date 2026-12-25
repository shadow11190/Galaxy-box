"""Append reviewed Xperia flagship model codes from Google's certified-device table."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("Xperia 1 VI", {"A401SO", "SO-51E", "SOG13", "XQ-EC44", "XQ-EC54", "XQ-EC72"}, "Qualcomm Snapdragon 8 Gen 3", 2024,
     "https://www.sony.co.uk/electronics/support/mobile-phones-tablets-mobile-phones/xperia-1-vi-256gb/specifications"),
    ("Xperia 1 VII", {"A501SO", "SO-51F", "SOG15", "XQ-FS44", "XQ-FS54", "XQ-FS72"}, "Qualcomm Snapdragon 8 Elite", 2025,
     "https://www.sony.co.uk/electronics/support/mobile-phones-tablets-mobile-phones/xperia-1-vii-256gb/specifications"),
]
path = ROOT / "catalog" / "phones-2018-curated.tsv"
existing = {r["model"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for name, models, soc, year, source in groups:
        matched = [r for r in rows if r["Retail Branding"] == "Sony" and r["Marketing Name"] == name and r["Model"] in models]
        assert {r["Model"] for r in matched} == models, (name, models - {r["Model"] for r in matched})
        for r in sorted(matched, key=lambda x: x["Model"]):
            if r["Model"] not in existing:
                f.write("\t".join(("Sony", r["Model"], r["Device"], name, soc, str(year), source)) + "\n")
