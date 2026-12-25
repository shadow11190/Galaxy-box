"""Import an unambiguous nubia foldable and tablet from Google certification."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
google = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
items = [
    ("phones-2018-curated.tsv", "ZTE", "nubia Flip 5G", "P745F01", "NX724J", "Qualcomm Snapdragon 7 Gen 1", "2024", "https://www.nubia.com/eu/products/smartphones/nubia/nubia-flip-5g.html | https://www.nubia.com/mx/frecuenciasnubia/"),
    ("tablets-2018-curated.tsv", "ZTE", "nubia Pad 3D II", "K68", "NP02J", "Qualcomm Snapdragon 8 Gen 2", "2024", "https://www.nubia.com/latam/news/zte-launches-the-world-s-first-5g-ai-eyewear-free-3d-tablet--nub.html"),
]
for file, brand, name, device, model, soc, year, source in items:
    assert any(r["Retail Branding"] == brand and r["Marketing Name"] == name and r["Device"] == device and r["Model"] == model for r in google), (name, model)
    path = ROOT / "catalog" / file
    existing = {(r["brand"], r["model"], r["device"]) for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
    if (brand, model, device) not in existing:
        with path.open("a", encoding="utf-8", newline="") as f:
            f.write("\t".join((brand, model, device, name, soc, year, source)) + "\n")

path = ROOT / "catalog" / "gpu-specs-curated.tsv"
existing = {r["soc"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
if "Qualcomm Snapdragon 7 Gen 1" not in existing:
    with path.open("a", encoding="utf-8", newline="") as f:
        f.write("Qualcomm Snapdragon 7 Gen 1\tAdreno（型號未公開）\thttps://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/documents/Snapdragon-7-Gen-1-Product-Brief.pdf\n")
