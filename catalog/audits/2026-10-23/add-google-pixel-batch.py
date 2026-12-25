"""Curate Pixel phones and tablet by Google's exact certified device labels."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("phones-2018-curated.tsv", "Pixel 8 Pro", "husky", "Google Tensor G3", 2023, "https://store.google.com/product/pixel_8_pro?hl=en-US"),
    ("phones-2018-curated.tsv", "Pixel 9 Pro", "caiman", "Google Tensor G4", 2024, "https://store.google.com/magazine/compare_pixel?hl=en-US&toggler0=Pixel+9+Pro+XL&toggler1=Pixel+9+Pro&toggler2=Pixel+9"),
    ("phones-2018-curated.tsv", "Pixel 10 Pro", "blazer", "Google Tensor G5", 2025, "https://store.google.com/product/pixel_10_pro_specs?hl=en-US"),
    ("phones-2018-curated.tsv", "Pixel 10 Pro XL", "mustang", "Google Tensor G5", 2025, "https://store.google.com/product/pixel_10_pro_specs?hl=en-US"),
    ("tablets-2018-curated.tsv", "Pixel Tablet", "tangorpro", "Google Tensor G2", 2023, "https://support.google.com/googlepixeltablet/answer/13555146?hl=en"),
]
for filename, name, device, soc, year, source in groups:
    path = ROOT / "catalog" / filename
    existing = {r["model"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
    matched = [r for r in rows if r["Retail Branding"] == "Google" and r["Marketing Name"] == name and r["Device"] == device]
    assert len(matched) == 1 and matched[0]["Model"] == name, (name, matched)
    with path.open("a", encoding="utf-8", newline="") as f:
        for r in matched:
            if r["Model"] not in existing:
                f.write("\t".join(("Google", r["Model"], device, name, soc, str(year), source)) + "\n")
