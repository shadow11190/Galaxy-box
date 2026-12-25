"""Add official LG G7, V60 and WING variants matched to Google records."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
google = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("LG G7 ThinQ", "judyln", {"LG-G710", "LM-G710", "LM-G710N", "LM-G710VM"}, "Qualcomm Snapdragon 845", "2018", "https://www.lg.com/global/newsroom/news/corporate/lg-g7-thinq-offers-deep-ai-integration-for-maximum-user-convenience/"),
    ("LG V60 ThinQ", "timelm", {"LM-V600", "LM-V600N"}, "Qualcomm Snapdragon 865", "2020", "https://www.lg.com/global/newsroom/news/corporate/lg-announces-v60-thinq-5g-with-lg-dual-screen-designed-for-a-truly-mobile-future-3/"),
    ("LG WING", "winglm", {"LM-F100", "LM-F100N"}, "Qualcomm Snapdragon 765G", "2020", "https://www.lg.com/us/mobile-phones/wing-5g/specs"),
]
path = ROOT / "catalog" / "phones-2018-curated.tsv"
existing = {(r["brand"], r["model"], r["device"]) for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
with path.open("a", encoding="utf-8", newline="") as f:
    for name, device, models, soc, year, source in groups:
        matched = [r for r in google if r["Retail Branding"] == "LGE" and r["Marketing Name"] == name and r["Device"] == device and r["Model"] in models]
        assert {r["Model"] for r in matched} == models, (name, models - {r["Model"] for r in matched})
        for r in sorted(matched, key=lambda x: x["Model"]):
            if ("LGE", r["Model"], device) not in existing:
                f.write("\t".join(("LGE", r["Model"], device, name, soc, year, source)) + "\n")
