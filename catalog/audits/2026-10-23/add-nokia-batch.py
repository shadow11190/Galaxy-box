"""Curate HMD-era Nokia phones and T21 tablet certified identities."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("phones-2018-curated.tsv", "Nokia G60 5G", {"APO_sprout"}, "Qualcomm Snapdragon 695", 2022, "https://www.hmd.com/es_es/nokia-g-60/specs"),
    ("phones-2018-curated.tsv", "Nokia XR21", {"SNT_sprout"}, "Qualcomm Snapdragon 695", 2023, "https://www.hmd.com/en_gb/nokia-xr-21/specs"),
    ("tablets-2018-curated.tsv", "Nokia T21", {"AGT", "AGTA"}, "UNISOC T612", 2022, "https://www.hmd.com/en_int/nokia-t-21/specs"),
]
for filename, name, devices, soc, year, source in groups:
    path = ROOT / "catalog" / filename
    existing = {(r["model"], r["device"]) for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
    matched = [r for r in rows if r["Retail Branding"] == "Nokia" and r["Marketing Name"] == name and r["Device"] in devices]
    assert {r["Device"] for r in matched} == devices, (name, devices - {r["Device"] for r in matched})
    with path.open("a", encoding="utf-8", newline="") as f:
        for r in sorted(matched, key=lambda x: x["Device"]):
            if (r["Model"], r["Device"]) not in existing:
                f.write("\t".join(("Nokia", r["Model"], r["Device"], name, soc, str(year), source)) + "\n")
