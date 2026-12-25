"""Curate Lenovo tablet codes supported by Lenovo PSREF and launch records."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("Lenovo Tab P12", "TB370FU", "MediaTek Dimensity 7050", 2023,
     "https://psref.lenovo.com/Detail/Tab_P12?M=ZACH0070IN | https://news.lenovo.com/pressroom/press-releases/lenovo-tab-p12-m10-5g-consumer-tablets-learning-mobility-multitasking/"),
    ("Lenovo Yoga Tab Plus", "TB520FU", "Qualcomm Snapdragon 8 Gen 3", 2025,
     "https://psref.lenovo.com/Detail/Yoga_Tab_Plus?M=ZAEG0110UA | https://news.lenovo.com/press-kits/ces-2025/yoga-tab-plus/"),
]
path = ROOT / "catalog" / "tablets-2018-curated.tsv"
existing = {r["model"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for name, model, soc, year, source in groups:
        matched = [r for r in rows if r["Retail Branding"] == "Lenovo" and r["Marketing Name"] == name and r["Model"] == model]
        assert len(matched) == 1, (name, model, matched)
        r = matched[0]
        if model not in existing:
            f.write("\t".join(("Lenovo", model, r["Device"], name, soc, str(year), source)) + "\n")
