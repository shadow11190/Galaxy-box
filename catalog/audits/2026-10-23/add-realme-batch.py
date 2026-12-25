"""Curate certified realme GT phones and Pad 2 variants."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("phones-2018-curated.tsv", "realme GT 6", {"RMX3851"}, "Qualcomm Snapdragon 8s Gen 3", 2024, "https://www.realme.com/sg/realme-gt-6"),
    ("phones-2018-curated.tsv", "realme GT 7 Pro", {"RMX5011"}, "Qualcomm Snapdragon 8 Elite", 2024, "https://www.realme.com/global/realme-gt-7-pro/specs"),
    ("tablets-2018-curated.tsv", "realme Pad 2", {"RMP2204", "RMP2205"}, "MediaTek Helio G99", 2023, "https://www.realme.com/in/realme-pad-2/specs"),
]
for filename, name, models, soc, year, source in groups:
    path = ROOT / "catalog" / filename
    existing = {r["model"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
    matched = [r for r in rows if r["Retail Branding"] == "realme" and r["Marketing Name"] == name and r["Model"] in models]
    assert {r["Model"] for r in matched} == models, (name, models - {r["Model"] for r in matched})
    with path.open("a", encoding="utf-8", newline="") as f:
        for r in sorted(matched, key=lambda x: x["Model"]):
            if r["Model"] not in existing:
                f.write("\t".join(("realme", r["Model"], r["Device"], name, soc, str(year), source)) + "\n")
