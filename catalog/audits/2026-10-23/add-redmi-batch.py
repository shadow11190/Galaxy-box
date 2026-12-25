"""Curate certified REDMI Note/Pad regional SKUs against Xiaomi specifications."""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))
groups = [
    ("phones-2018-curated.tsv", "Redmi Note 13 Pro+", {"23090RA98C"}, "MediaTek Dimensity 7200-Ultra", 2023, "https://ir.mi.com/system/files-encrypted/nasdaq_kms/assets/2024/04/25/5-36-08/2023%20Annual%20Report.pdf"),
    ("phones-2018-curated.tsv", "Redmi Note 13 Pro+ 5G", {"23090RA98G", "23090RA98I", "24040RA98R"}, "MediaTek Dimensity 7200-Ultra", 2024, "https://www.mi.com/my/product/redmi-note-13-pro-plus-5g/specs/"),
    ("phones-2018-curated.tsv", "Redmi Note 14 Pro+ 5G", {"24115RA8EG", "24115RA8EI"}, "Qualcomm Snapdragon 7s Gen 3", 2025, "https://www.mi.com/uk/support/faq/details/KA-524664/"),
    ("tablets-2018-curated.tsv", "Redmi Pad Pro", {"2405CRPFDC", "2405CRPFDG", "2405CRPFDI"}, "Qualcomm Snapdragon 7s Gen 2", 2024, "https://www.mi.com/sg/product/redmi-pad-pro/specs/"),
    ("tablets-2018-curated.tsv", "Redmi Pad Pro 5G", {"24074RPD2C", "24074RPD2G"}, "Qualcomm Snapdragon 7s Gen 2", 2024, "https://www.mi.com/ph/support/faq/details/KA-235524/"),
]
for filename, name, models, soc, year, source in groups:
    path = ROOT / "catalog" / filename
    existing = {r["model"] for r in csv.DictReader(path.open(encoding="utf-8"), delimiter="\t")}
    matched = [r for r in rows if r["Retail Branding"] == "Redmi" and r["Marketing Name"] == name and r["Model"] in models]
    assert {r["Model"] for r in matched} == models, (name, models - {r["Model"] for r in matched})
    with path.open("a", encoding="utf-8", newline="") as f:
        for r in sorted(matched, key=lambda x: x["Model"]):
            if r["Model"] not in existing:
                f.write("\t".join(("Redmi", r["Model"], r["Device"], name, soc, str(year), source)) + "\n")
