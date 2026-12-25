"""Add the unambiguous Google-certified ZTE Axon 30 Ultra variant."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
path = ROOT / "catalog" / "phones-2018-curated.tsv"
matched = [r for r in csv.DictReader(GOOGLE.open(encoding="utf-16"))
           if r["Retail Branding"] == "ZTE"
           and r["Marketing Name"] == "ZTE Axon 30 Ultra 5G"
           and r["Device"] == "P875A11"
           and r["Model"] == "ZTE A2022PG"]
assert len(matched) == 1
existing = {(r["brand"], r["model"]) for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
if ("ZTE", "ZTE A2022PG") not in existing:
    with path.open("a", encoding="utf-8", newline="") as f:
        f.write("\t".join(("ZTE", "ZTE A2022PG", "P875A11", "ZTE Axon 30 Ultra 5G",
                           "Qualcomm Snapdragon 888", "2021",
                           "https://www.zte.com.cn/global/about/news/20210415e2.html")) + "\n")
