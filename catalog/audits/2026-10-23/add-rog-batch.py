"""Add exact Google-certified ROG Phone 6, 6D Ultimate, 7, and 9 FE variants."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
google = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("ROG Phone 6 series", "ASUS_AI2201", {"ASUS_AI2201_A", "ASUS_AI2201_B", "ASUS_AI2201_C", "ASUS_AI2201_D"}, "Qualcomm Snapdragon 8+ Gen 1", "2022", "https://rog.asus.com/phones/rog-phone-6-model/"),
    ("ROG Phone 6D Ultimate", "ASUS_AI2203", {"ASUS_AI2203_C", "ASUS_AI2203_D"}, "MediaTek Dimensity 9000+", "2022", "https://rog.asus.com/ro/phones/rog-phone-6d-ultimate-model/spec/"),
    ("ROG Phone 7 series", "ASUS_AI2205", {"ASUS_AI2205_A", "ASUS_AI2205_C"}, "Qualcomm Snapdragon 8 Gen 2", "2023", "https://rog.asus.com/phones/rog-phone-7/spec/"),
    ("ROG Phone 9 FE", "ASUS_AI2401", {"ASUS_AI2401_N"}, "Qualcomm Snapdragon 8 Gen 3", "2025", "https://rog.asus.com/ph/phones/rog-phone-9-fe/spec/"),
]
path = ROOT / "catalog" / "phones-2018-curated.tsv"
existing = {(r["brand"], r["model"], r["device"]) for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for name, device, models, soc, year, source in groups:
        matched = [r for r in google if r["Retail Branding"] == "Asus" and r["Marketing Name"] == name and r["Device"] == device and r["Model"] in models]
        assert {r["Model"] for r in matched} == models, (name, models - {r["Model"] for r in matched})
        for r in sorted(matched, key=lambda x: x["Model"]):
            if ("Asus", r["Model"], device) not in existing:
                f.write("\t".join(("Asus", r["Model"], device, name, soc, year, source)) + "\n")
