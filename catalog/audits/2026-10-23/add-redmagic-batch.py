"""Import REDMAGIC Google-certified SKUs with manufacturer-confirmed SoCs."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
google = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
items = [
    ("Nubia", "REDMAGIC 10 Air", "PQ83A06", "NX779J", "Qualcomm Snapdragon 8 Gen 3", "2025", "https://uk.redmagic.gg/pages/redmagic-10-air-specs"),
    ("ZTE", "REDMAGIC 9 Pro", "NX769J", "NX769J", "Qualcomm Snapdragon 8 Gen 3", "2024", "https://jp.redmagic.gg/blogs/product-information/redmagic-9-pro"),
    ("ZTE", "REDMAGIC 10 Pro", "NX789J", "NX789J", "Qualcomm Snapdragon 8 Elite", "2024", "https://uk.redmagic.gg/blogs/product-information/redmagic-10-pro-powered-by-snapdragon-8-elite-the-chipset-set-to-change-the-game"),
]
path = ROOT / "catalog" / "phones-2018-curated.tsv"
existing = {(r["brand"], r["model"], r["device"]) for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for brand, name, device, model, soc, year, source in items:
        assert any(r["Retail Branding"] == brand and r["Marketing Name"] == name and r["Device"] == device and r["Model"] == model for r in google), (name, model)
        if (brand, model, device) not in existing:
            f.write("\t".join((brand, model, device, name, soc, year, source)) + "\n")
