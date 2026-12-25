"""Add unambiguous ASUS Zenfone and ROG Phone 8 certified rows."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("Zenfone 10", {"ASUS_AI2302"}, "Qualcomm Snapdragon 8 Gen 2", 2023, "https://www.asus.com/us/mobile-handhelds/phones/zenfone/zenfone-10/techspec/"),
    ("Zenfone 11 Ultra", {"ASUS_AI2401_H"}, "Qualcomm Snapdragon 8 Gen 3", 2024, "https://www.asus.com/us/mobile-handhelds/phones/zenfone/zenfone-11-ultra/techspec/"),
    ("ROG Phone 8 series", {"ASUS_AI2401_A", "ASUS_AI2401_C", "ASUS_AI2401_D"}, "Qualcomm Snapdragon 8 Gen 3", 2024, "https://rog.asus.com/phones/rog-phone-8/spec/"),
]
path = ROOT / "catalog" / "phones-2018-curated.tsv"
existing = {r["model"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for name, models, soc, year, source in groups:
        matched = [r for r in rows if r["Retail Branding"] == "Asus" and r["Marketing Name"] == name and r["Model"] in models]
        assert {r["Model"] for r in matched} == models, (name, models - {r["Model"] for r in matched})
        for r in sorted(matched, key=lambda x: x["Model"]):
            if r["Model"] not in existing:
                f.write("\t".join(("Asus", r["Model"], r["Device"], name, soc, str(year), source)) + "\n")
