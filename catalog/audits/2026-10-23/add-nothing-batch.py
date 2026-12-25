"""Add official Nothing/CMF SoC variants and exact Google-certified device rows."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
google = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
processor_rows = [
    ("MediaTek Dimensity 7200 Pro", "Dimensity 7200 Pro", "TSMC 4 nm（第二代）", "8-core; up to 2.8 GHz", "https://checkout.nothing.tech/pages/phone-2a"),
    ("MediaTek Dimensity 7350 Pro", "Dimensity 7350 Pro", "TSMC 4 nm（第二代）", "8-core; up to 3.0 GHz", "https://nothing.tech/pages/phone-2a-plus"),
    ("MediaTek Dimensity 7300 Pro", "Dimensity 7300 Pro", "TSMC 4 nm", "8-core; up to 2.5 GHz", "https://checkout-eu.nothing.tech/pages/cmf-phone-2-pro"),
]
path = ROOT / "catalog" / "processors-curated.tsv"
existing = {r["name"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for row in processor_rows:
        if row[0] not in existing:
            f.write("\t".join(row) + "\n")

gpu_rows = [
    ("MediaTek Dimensity 7200 Pro", "Mali-G610 MC4", "https://checkout-eu.nothing.tech/pages/phone-2a-plus"),
    ("MediaTek Dimensity 7350 Pro", "Mali-G610 MC4", "https://checkout-eu.nothing.tech/pages/phone-2a-plus"),
    ("MediaTek Dimensity 7300 Pro", "Mali-G615（核心數未公開）", "https://www.mediatek.com/products/smartphones/mediatek-dimensity-7300 | https://checkout-eu.nothing.tech/pages/cmf-phone-2-pro"),
]
path = ROOT / "catalog" / "gpu-specs-curated.tsv"
existing = {r["soc"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for row in gpu_rows:
        if row[0] not in existing:
            f.write("\t".join(row) + "\n")

items = [
    ("Nothing", "Nothing Phone (1)", "Spacewar", "A063", "Qualcomm Snapdragon 778G+", "2022", "https://us.nothing.tech/pages/phone-1"),
    ("Nothing", "Nothing Phone (2)", "Pong", "A065", "Qualcomm Snapdragon 8+ Gen 1", "2023", "https://in.nothing.tech/pages/phone-2"),
    ("Nothing", "Nothing Phone (2)", "Pong", "AIN065", "Qualcomm Snapdragon 8+ Gen 1", "2023", "https://in.nothing.tech/pages/phone-2"),
    ("Nothing", "Nothing Phone (2a)", "Pacman", "A142", "MediaTek Dimensity 7200 Pro", "2024", "https://checkout.nothing.tech/pages/phone-2a"),
    ("Nothing", "Nothing Phone (2a) Plus", "PacmanPro", "A142P", "MediaTek Dimensity 7350 Pro", "2024", "https://nothing.tech/pages/phone-2a-plus"),
    ("Nothing", "Nothing Phone (3)", "Metroid", "A024", "Qualcomm Snapdragon 8s Gen 4", "2025", "https://jp.nothing.tech/products/phone-3"),
    ("Nothing", "Nothing Phone (3a)", "Asteroids", "A059", "Qualcomm Snapdragon 7s Gen 3", "2025", "https://lt.nothing.tech/pages/phone-3a"),
    ("Nothing", "Nothing Phone (3a) Pro", "Asteroids", "A059P", "Qualcomm Snapdragon 7s Gen 3", "2025", "https://nothing.tech/products/phone-3a-pro"),
    ("CMF by Nothing", "CMF by Nothing Phone 1", "Tetris", "A015", "MediaTek Dimensity 7300", "2024", "https://checkout-eu.nothing.tech/pages/cmf-phone-1"),
    ("CMF by Nothing", "CMF Phone 2 Pro", "Galaga", "A001", "MediaTek Dimensity 7300 Pro", "2025", "https://checkout-eu.nothing.tech/pages/cmf-phone-2-pro"),
]
path = ROOT / "catalog" / "phones-2018-curated.tsv"
existing = {(r["brand"], r["model"], r["device"]) for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for brand, name, device, model, soc, year, source in items:
        assert any(r["Retail Branding"] == brand and r["Marketing Name"] == name and r["Device"] == device and r["Model"] == model for r in google), (brand, name, model)
        if (brand, model, device) not in existing:
            f.write("\t".join((brand, model, device, name, soc, year, source)) + "\n")
