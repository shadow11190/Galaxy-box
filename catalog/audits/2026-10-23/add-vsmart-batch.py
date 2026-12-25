"""Add Vsmart Aris / Aris Pro / Live from VinSmart parent-company releases."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
google = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
path = ROOT / "catalog" / "processors-curated.tsv"
existing = {r["name"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
if "Qualcomm Snapdragon 675" not in existing:
    with path.open("a", encoding="utf-8", newline="") as f:
        f.write("Qualcomm Snapdragon 675\tSM6150|Snapdragon 675\t11 nm\t8 × Kryo 460; up to 2.0 GHz\thttps://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/documents/snapdragon_product_brief_675.pdf\n")
path = ROOT / "catalog" / "gpu-specs-curated.tsv"
existing = {r["soc"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for soc, gpu, source in [
        ("Qualcomm Snapdragon 675", "Adreno 612", "https://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/documents/snapdragon_product_brief_675.pdf"),
        ("Qualcomm Snapdragon 730", "Adreno 618", "https://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/documents/qualcomm-snapdragon-730-mobile-platform-product-brief.pdf"),
    ]:
        if soc not in existing:
            f.write("\t".join((soc, gpu, source)) + "\n")
items = [
    ("Aris", "jacaranda", "Aris", "Qualcomm Snapdragon 730", "2020", "https://www.vingroup.net/tin-tuc-su-kien/bai-viet/2237/vinsmart-ra-mat-aris-pro-dien-thoai-camera-an-dau-tien-tai-viet-nam"),
    ("Aris Pro", "jacarandapro", "Aris Pro", "Qualcomm Snapdragon 730", "2020", "https://www.vingroup.net/tin-tuc-su-kien/bai-viet/2237/vinsmart-ra-mat-aris-pro-dien-thoai-camera-an-dau-tien-tai-viet-nam"),
    ("Live", "V620A", "Live", "Qualcomm Snapdragon 675", "2019", "https://vingroup.net/vi/tin-tuc-su-kien/bai-viet/2087/vinsmart-ra-mat-tai-thi-truong-nga"),
]
path = ROOT / "catalog" / "phones-2018-curated.tsv"
existing = {(r["brand"], r["model"], r["device"]) for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for name, device, model, soc, year, source in items:
        assert any(r["Retail Branding"] == "Vsmart" and r["Marketing Name"] == name and r["Device"] == device and r["Model"] == model for r in google), (name, model)
        if ("Vsmart", model, device) not in existing:
            f.write("\t".join(("Vsmart", model, device, name, soc, year, source)) + "\n")
