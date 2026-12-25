"""Add individually sourced HONOR phone and tablet SKUs from Google Play's device list.

The exact marketing name, model and device code must match the cached Google row.
The chipset source is HONOR's own product/specification page. Re-running is safe.
"""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
GOOGLE_ROWS = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))

# kind, Google marketing name, exact models, SoC catalog name, release year, HONOR source
FACTS = [
    ("phone", "HONOR Magic4 Pro", ("LGE-NX9",), "Qualcomm Snapdragon 8 Gen 1", 2022, "https://www.honor.com/content/dam/honor/si/support/product-manual/honor-magic4-pro-qsg.pdf"),
    ("phone", "HONOR Magic5 Pro", ("PGT-N19",), "Qualcomm Snapdragon 8 Gen 2", 2023, "https://www.honor.com/content/dam/honor/hr/support/product-manual/honor-magic5-pro-qsg.pdf"),
    ("phone", "HONOR Magic V2", ("VER-N49",), "Qualcomm Snapdragon 8 Gen 2", 2023, "https://www.honor.com/global/phones/honor-magic-v2/"),
    ("phone", "HONOR Magic V3", ("FCP-N49",), "Qualcomm Snapdragon 8 Gen 3", 2024, "https://www.honor.com/de/phones/honor-magic-v3/spec/"),
    ("phone", "HONOR Magic6 Lite 5G", ("ALI-NX1", "ALI-NX3"), "Qualcomm Snapdragon 6 Gen 1", 2024, "https://www.honor.com/fr/phones/honor-magic6-lite/spec/"),
    ("phone", "HONOR 200", ("ELI-NX9",), "Qualcomm Snapdragon 7 Gen 3", 2024, "https://www.honor.com/za/phones/honor-200/spec/"),
    ("phone", "HONOR 200 Pro", ("ELP-NX9",), "Qualcomm Snapdragon 8s Gen 3", 2024, "https://www.honor.com/fr/phones/honor-200-pro/spec/"),
    ("phone", "Honor 200 Lite", ("LLY-NX1", "LLY-NX3"), "MediaTek Dimensity 6080", 2024, "https://www.honor.com/cl/phones/honor-200-lite/spec/"),
    ("phone", "HONOR Magic7", ("PTP-N29",), "Qualcomm Snapdragon 8 Elite", 2025, "https://www.honor.com/global/phones/honor-magic7/spec/"),
    ("phone", "HONOR Magic7 Lite", ("BRP-NX1M", "BRP-NX3"), "Qualcomm Snapdragon 6 Gen 1", 2025, "https://www.honor.com/pl/phones/honor-magic7-lite/spec/"),
    ("phone", "HONOR Magic V5", ("MBH-N49",), "Qualcomm Snapdragon 8 Elite", 2025, "https://www.honor.com/uk/phones/honor-magic-v5/spec/"),
    ("phone", "HONOR 400", ("DNY-NX9",), "Qualcomm Snapdragon 7 Gen 3", 2025, "https://www.honor.com/uk/shop/buying-guide/introducing-honor-600-series/"),
    ("phone", "HONOR 400 Pro", ("DNP-NX9",), "Qualcomm Snapdragon 8 Gen 3", 2025, "https://www.honor.com/sd/phones/honor-400-pro/spec/"),
    ("phone", "HONOR 400 Lite", ("ABR-NX1", "ABR-NX3"), "MediaTek Dimensity 7025-Ultra", 2025, "https://www.honor.com/my/phones/honor-400-lite/spec/"),
    ("phone", "HONOR 400 Smart", ("LGN-NX1", "LGN-NX3"), "Qualcomm Snapdragon 6s Gen 3", 2025, "https://www.honor.com/uk/phones/honor-400-smart-5g/buy/"),
    ("phone", "HONOR 500", ("MEY-AN00",), "Qualcomm Snapdragon 8s Gen 4", 2025, "https://www.honor.com/ie/news/honor-500-launch/"),
    ("phone", "HONOR 600", ("VKJ-NX9",), "Qualcomm Snapdragon 7 Gen 4", 2026, "https://www.honor.com/global/news/honor-600-series-launch/"),
    ("phone", "HONOR 600 Pro", ("VKP-NX9",), "Qualcomm Snapdragon 8 Elite", 2026, "https://www.honor.com/global/news/honor-600-series-launch/"),
    ("phone", "HONOR 600 Lite", ("LNA-NX1",), "MediaTek Dimensity 7100 Elite", 2026, "https://www.honor.com/sg/phones/honor-600-lite/spec/"),
    ("phone", "HONOR 600 Smart 5G", ("MRK-NX1",), "Qualcomm Snapdragon 4 Gen 4", 2026, "https://www.honor.com/ro/news/honor-lanseaza-honor-600-smart-5g/"),
    ("phone", "HONOR 600 Elite", ("MRK-NX3",), "Qualcomm Snapdragon 4 Gen 4", 2026, "https://www.honor.com/mx/phones/honor-600-elite-5g/spec/"),
    ("phone", "HONOR Magic8 pro", ("BKQ-N49",), "Qualcomm Snapdragon 8 Elite Gen 5", 2025, "https://www.honor.com/global/phones/honor-magic8-pro/"),
    ("phone", "HONOR Magic8 Lite", ("MTN-NX1M", "MTN-NX3"), "Qualcomm Snapdragon 6 Gen 4", 2025, "https://www.honor.com/it/phones/honor-magic8-lite/spec/"),
    ("phone", "荣耀Magic8 Pro Air", ("LDY-AN00",), "MediaTek Dimensity 9500", 2026, "https://www.honor.com/cn/phones/honor-magic8-pro-air/spec/"),
    ("phone", "HONOR Magic V6", ("PNM-N49",), "Qualcomm Snapdragon 8 Elite Gen 5", 2026, "https://www.honor.com/sg/phones/honor-magic-v6/spec/"),
    ("phone", "HONOR  X9d", ("MTN-NX1",), "Qualcomm Snapdragon 6 Gen 4", 2025, "https://www.honor.com/my/phones/honor-x9d/spec/"),
    ("phone", "荣耀Power2", ("SER-AN00",), "MediaTek Dimensity 8500 Elite", 2026, "https://www.honor.com/cn/news/honor-power2-launch/"),
    ("phone", "荣耀X80 Pro Max", ("BSN-AN00",), "Qualcomm Snapdragon 6 Gen 5", 2026, "https://www.honor.com/cn/phones/honor-x80-pro-max/ | https://club.honor.com/cn/thread-30266571-1-1.html"),
    ("tablet", "HONOR Pad 10", ("HEY3-N09", "HEY3-W00"), "Qualcomm Snapdragon 7 Gen 3", 2025, "https://www.honor.com/za/tablets/honor-pad-10/spec/"),
    ("tablet", "HONOR Pad 20", ("HEY4-N09", "HEY4-W09"), "Qualcomm Snapdragon 7 Gen 3", 2026, "https://www.honor.com/global/tablets/honor-pad-20/"),
    ("tablet", "HONOR Pad 20 Pro", ("MLA-W09",), "Qualcomm Snapdragon 8s Gen 4", 2026, "https://www.honor.com/global/tablets/honor-pad-20-pro/"),
    ("tablet", "HONOR MagicPad3", ("CGA-W00",), "Qualcomm Snapdragon 8 Gen 3", 2025, "https://www.honor.com/global/tablets/honor-magicpad-3/"),
    ("tablet", "HONOR MagicPad4", ("YLE-W09",), "Qualcomm Snapdragon 8 Gen 5", 2026, "https://www.honor.com/ae-en/tablets/honor-magicpad-4/spec/"),
    ("tablet", "荣耀平板GT2 Pro", ("CHG-W60",), "Qualcomm Snapdragon 8 Gen 3", 2025, "https://www.honor.com/cn/tablets/honor-pad-gt-2-pro/"),
    ("tablet", "MagicPad3 Pro 13.3", ("YLP-W00",), "Qualcomm Snapdragon 8 Elite Gen 5", 2025, "https://www.honor.com/global/news/honor-snapdragon-summit-2025/"),
]

new_processors = [
    ("MediaTek Dimensity 7025-Ultra", "Dimensity 7025-Ultra", "", "2 × Cortex-A78 + 6 × Cortex-A55", "https://www.honor.com/my/phones/honor-400-lite/spec/"),
    ("MediaTek Dimensity 7100 Elite", "Dimensity 7100 Elite", "", "4 × Cortex-A78 + 4 × Cortex-A55", "https://www.honor.com/sg/phones/honor-600-lite/spec/"),
    ("Qualcomm Snapdragon 4 Gen 4", "Snapdragon 4 Gen 4", "", "2 × Cortex-A78 + 6 × Cortex-A55", "https://www.honor.com/mx/phones/honor-600-elite-5g/spec/"),
    ("MediaTek Dimensity 8500 Elite", "Dimensity 8500 Elite", "", "", "https://www.honor.com/cn/news/honor-power2-launch/"),
    ("Qualcomm Snapdragon 6 Gen 5", "Snapdragon 6 Gen 5", "", "", "https://www.qualcomm.com/smartphones/products/6-series/snapdragon-6-gen-5-mobile-platform | https://club.honor.com/cn/thread-30266571-1-1.html"),
]
new_gpus = [
    ("MediaTek Dimensity 7025-Ultra", "IMG BXM-8-256", "https://www.honor.com/my/phones/honor-400-lite/spec/"),
    ("MediaTek Dimensity 7100 Elite", "Mali-G610 MC2", "https://www.honor.com/sg/phones/honor-600-lite/spec/"),
    ("Qualcomm Snapdragon 4 Gen 4", "Adreno 613", "https://www.honor.com/mx/phones/honor-600-elite-5g/spec/"),
    ("MediaTek Dimensity 6080", "Mali-G57 MC2", "https://www.honor.com/cl/phones/honor-200-lite/spec/"),
]

processor_file = ROOT / "catalog/processors-curated.tsv"
known_processors = {r["name"] for r in csv.DictReader(processor_file.open(encoding="utf-8"), delimiter="\t")}
for _, name, models, soc, _, _ in FACTS:
    assert soc in known_processors or soc in {p[0] for p in new_processors}, soc
    for model in models:
        matches = [r for r in GOOGLE_ROWS if r["Retail Branding"] == "Honor" and r["Marketing Name"] == name and r["Model"] == model]
        assert len(matches) == 1 and matches[0]["Device"], (name, model, matches)

with processor_file.open("a", encoding="utf-8", newline="") as f:
    for row in new_processors:
        if row[0] not in known_processors:
            f.write("\t".join(row) + "\n")

gpu_file = ROOT / "catalog/gpu-specs-curated.tsv"
known_gpus = {r["soc"] for r in csv.DictReader(gpu_file.open(encoding="utf-8"), delimiter="\t")}
with gpu_file.open("a", encoding="utf-8", newline="") as f:
    for row in new_gpus:
        if row[0] not in known_gpus:
            f.write("\t".join(row) + "\n")

counts = {"phone": 0, "tablet": 0}
for kind in counts:
    target = ROOT / "catalog" / ("phones-2018-curated.tsv" if kind == "phone" else "tablets-2018-curated.tsv")
    existing = {(r["brand"], r["model"], r["device"], r["name"]) for r in csv.DictReader(target.open(encoding="utf-8"), delimiter="\t")}
    with target.open("a", encoding="utf-8", newline="") as f:
        for fact_kind, name, models, soc, year, source in FACTS:
            if fact_kind != kind:
                continue
            for model in models:
                g = next(r for r in GOOGLE_ROWS if r["Retail Branding"] == "Honor" and r["Marketing Name"] == name and r["Model"] == model)
                identity = ("Honor", model, g["Device"], name)
                if identity not in existing:
                    f.write("\t".join((*identity, soc, str(year), source)) + "\n")
                    counts[kind] += 1
                    existing.add(identity)
print(counts)
