"""Add October-2026 HONOR Magic9 models absent from the cached Google list.

HONOR confirms exact model/market name/SoC; the device code comes from the second page named in each row.
"""
import csv
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
variants = ROOT / "catalog/independently-verified-variants.tsv"
processors = ROOT / "catalog/processors-curated.tsv"
gpus = ROOT / "catalog/gpu-specs-curated.tsv"

facts = [
    ("Honor", "MLY-AN00", "hnmly", "HONOR Magic9", "Qualcomm Snapdragon 8 Elite Gen 5", "中國大陸版／2026-09", "https://www.honor.com/cn/shop/product/10086225001424.html?cid=132367 | https://devcheck.app/devices/honor/hnmly"),
    ("Honor", "MLM-AN00", "hnmlm", "HONOR Magic9 超能版", "Qualcomm Snapdragon 8 Elite Gen 5", "中國大陸版／2026-09", "https://www.honor.com/cn/shop/product/10086019084925.html?cid=132357 | https://devcheck.app/devices/honor/hnmlm"),
    ("Honor", "WKL-AN20", "hnwkl", "HONOR Magic9 Pro Max", "Qualcomm Snapdragon 8 Elite Extreme Gen 6", "中國大陸版／2026-09", "https://www.honor.com/cn/shop/product/10086407229464.html?cid=132367 | https://devcheck.app/devices/honor/hnwkl"),
]
known = {(r["brand"], r["model"], r["device"], r["name"]) for r in csv.DictReader(variants.open(encoding="utf-8"), delimiter="\t")}
with variants.open("a", encoding="utf-8", newline="") as f:
    for row in facts:
        if row[:4] not in known:
            f.write("\t".join(row) + "\n")

name = "Qualcomm Snapdragon 8 Elite Extreme Gen 6"
known_processors = {r["name"] for r in csv.DictReader(processors.open(encoding="utf-8"), delimiter="\t")}
if name not in known_processors:
    with processors.open("a", encoding="utf-8", newline="") as f:
        f.write("\t".join((name, "SM8975|Snapdragon 8 Elite Extreme Gen 6", "2 nm", "2 × Qualcomm Oryon Prime + 6 × Qualcomm Oryon Performance", "https://www.qualcomm.com/smartphones/products/8-series/snapdragon-8-elite-extreme-gen-6-mobile-platform | https://devcheck.app/devices/honor/hnwkl")) + "\n")
known_gpus = {r["soc"] for r in csv.DictReader(gpus.open(encoding="utf-8"), delimiter="\t")}
if name not in known_gpus:
    with gpus.open("a", encoding="utf-8", newline="") as f:
        f.write("\t".join((name, "Adreno 850", "https://www.honor.com/cn/shop/product/10086407229464.html?cid=132367")) + "\n")
print("Magic9 verified model codes:", ", ".join(row[1] for row in facts))
