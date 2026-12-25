"""Add Fairphone 3/4/5; defer Gen 6 because Google reuses one model for 6 and 6+."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
google = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
processors = [
    ("Qualcomm Snapdragon 632", "SDM632|Snapdragon 632", "14 nm", "8 × Kryo 250; up to 1.8 GHz", "https://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/documents/snapdragon_product_brief_632.pdf"),
    ("Qualcomm QCM6490", "QCM6490", "", "Octa-core", "https://www.fairphone.com/wp-content/uploads/2023/08/Press_release_Fairphone_5.pdf"),
]
path = ROOT / "catalog" / "processors-curated.tsv"
existing = {r["name"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for row in processors:
        if row[0] not in existing:
            f.write("\t".join(row) + "\n")
gpu = [
    ("Qualcomm Snapdragon 632", "Adreno 506", "https://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/documents/snapdragon_product_brief_632.pdf"),
    ("Qualcomm Snapdragon 750G", "Adreno 619", "https://www.qualcomm.com/media/documents/files/snapdragon-750g-5g-mobile-platform-product-brief.pdf"),
    ("Qualcomm QCM6490", "Adreno（原廠文件型號衝突）", "https://admin.fairphone.com/fairphone-5-e-operating-system | https://www.fairphone.com/wp-content/uploads/2023/12/Fairphone-5-Information-on-how-to-repair-and-recycle.pdf"),
]
path = ROOT / "catalog" / "gpu-specs-curated.tsv"
existing = {r["soc"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for row in gpu:
        if row[0] not in existing:
            f.write("\t".join(row) + "\n")
items = [
    ("Fairphone3", "FP3", "FP3", "Qualcomm Snapdragon 632", "2019", "https://www.fairphone.com/wp-content/uploads/2019/08/FP3-Press-Release-INT.pdf"),
    ("Fairphone4", "FP4", "FP4", "Qualcomm Snapdragon 750G", "2021", "https://www.fairphone.com/wp-content/uploads/2021/09/Fairphones-modular-5G-smartphone-proves-the-latest-tech-can-be-made-sustainably.pdf"),
    ("Fairphone 5 5G", "FP5", "FP5", "Qualcomm QCM6490", "2023", "https://www.fairphone.com/wp-content/uploads/2023/08/Press_release_Fairphone_5.pdf"),
]
path = ROOT / "catalog" / "phones-2018-curated.tsv"
existing = {(r["brand"], r["model"], r["device"]) for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for name, device, model, soc, year, source in items:
        assert any(r["Retail Branding"] == "Fairphone" and r["Marketing Name"] == name and r["Device"] == device and r["Model"] == model for r in google), (name, model)
        if ("Fairphone", model, device) not in existing:
            f.write("\t".join(("Fairphone", model, device, name, soc, year, source)) + "\n")
