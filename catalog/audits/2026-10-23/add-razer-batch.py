"""Add the Razer Phone 2 aura device with official 2018 launch specification."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
assert any(r["Retail Branding"] == "Razer" and r["Marketing Name"] == "Phone 2" and r["Device"] == "aura" and r["Model"] == "Phone 2" for r in csv.DictReader(GOOGLE.open(encoding="utf-16")))
path = ROOT / "catalog" / "phones-2018-curated.tsv"
existing = {(r["brand"], r["model"], r["device"]) for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
if ("Razer", "Phone 2", "aura") not in existing:
    with path.open("a", encoding="utf-8", newline="") as f:
        f.write("Razer\tPhone 2\taura\tPhone 2\tQualcomm Snapdragon 845\t2018\thttps://www.razer.com/newsroom/product-news/razer-announces-the-razer-phone-2 | https://mysupport.razer.com/app/answers/detail/a_id/3758/kw/battery%2Bissues\n")
