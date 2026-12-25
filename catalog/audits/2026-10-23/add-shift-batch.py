"""Add SHIFT6mq and SHIFTphone 8; exclude SHIFT6m, which shipped Android 8."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
google = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
items = [
    ("SHIFT6mq", "axolotl", "SHIFT6mq", "Qualcomm Snapdragon 845", "2020", "https://www.shift.eco/en/shift6mq/ | https://www.shift.eco/hilfe_faqs/welche-shiftphone-modelle-wurden-bereits-entwickelt/"),
    ("SHIFTphone 8", "otter", "SHIFTphone 8", "Qualcomm QCM6490", "2024", "https://shop.shift.eco/shiftphone-8 | https://www.shift.eco/hilfe_faqs/welche-shiftphone-modelle-wurden-bereits-entwickelt/"),
]
path = ROOT / "catalog" / "phones-2018-curated.tsv"
existing = {(r["brand"], r["model"], r["device"]) for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for name, device, model, soc, year, source in items:
        assert any(r["Retail Branding"] == "SHIFT" and r["Marketing Name"] == name and r["Device"] == device and r["Model"] == model for r in google), (name, model)
        if ("SHIFT", model, device) not in existing:
            f.write("\t".join(("SHIFT", model, device, name, soc, year, source)) + "\n")
