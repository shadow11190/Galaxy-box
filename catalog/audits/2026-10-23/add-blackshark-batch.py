"""Add Black Shark 3/3 Pro/4 Pro H0 variants backed by certification and OEM specs."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
google = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
items = [
    ("Black shark 4 pro", "kaiser-os", "SHARK KSR-H0", "Black shark 4 pro", "Qualcomm Snapdragon 888", "2022", "https://blackshark.gg/blogs/press-room/black-shark-releases-the-120w-fast-charging-gaming-flagship-black-shark-4-pro-globally"),
]
path = ROOT / "catalog" / "phones-2018-curated.tsv"
existing = {(r["brand"], r["model"], r["device"]) for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for google_name, device, model, name, soc, year, source in items:
        assert any(r["Retail Branding"] == "Blackshark" and r["Marketing Name"] == google_name and r["Device"] == device and r["Model"] == model for r in google), (name, model)
        if ("Blackshark", model, device) not in existing:
            f.write("\t".join(("Blackshark", model, device, name, soc, year, source)) + "\n")
