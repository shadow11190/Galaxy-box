"""Append source-checked Mainland China HONOR phone/tablet variants.

Google's model and Android device code must match exactly. The HONOR product
page supplies the chipset; a shared family name never supplies it by itself.
"""
import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GOOGLE = Path(sys.argv[1])  # supported_devices.csv of Google Play, saved on this computer
google_rows = list(csv.DictReader(GOOGLE.open(encoding="utf-16")))

# kind, Google marketing name, exact model IDs, normalized SoC, year, product source
facts = [
    ("phone", "HONOR 100", ("MAA-AN00",), "Qualcomm Snapdragon 7 Gen 3", 2023, "https://www.honor.com/cn/phones/honor-100/"),
    ("phone", "HONOR 100 Pro", ("MAA-AN10",), "Qualcomm Snapdragon 8 Gen 2", 2023, "https://www.honor.com/cn/phones/honor-100-pro/spec/"),
    ("phone", "HONOR 90 GT", ("MAG-AN00",), "Qualcomm Snapdragon 8 Gen 2", 2023, "https://www.honor.com/cn/phones/honor-90-gt/"),
    ("phone", "HONOR Magic6", ("BVL-AN00",), "Qualcomm Snapdragon 8 Gen 3", 2024, "https://www.honor.com/cn/news/magic-6-all-series/"),
    ("phone", "HONOR 200", ("ELI-AN00",), "Qualcomm Snapdragon 7 Gen 3", 2024, "https://www.honor.com/cn/phones/honor-200/"),
    ("phone", "HONOR 200 Pro", ("ELP-AN00",), "Qualcomm Snapdragon 8s Gen 3", 2024, "https://www.honor.com/cn/phones/honor-200-pro/"),
    ("phone", "荣耀X60", ("BRC-AN00",), "MediaTek Dimensity 7025-Ultra", 2024, "https://www.honor.com/cn/phones/honor-x60/spec/"),
    ("phone", "荣耀X60 PRO", ("BRP-AN00", "BRP-AN80"), "Qualcomm Snapdragon 6 Gen 1", 2024, "https://www.honor.com/cn/phones/honor-x60-pro/ | https://club.honor.com/cn/thread-28900554-1-1.html"),
    ("phone", "荣耀Power", ("DVD-AN00", "DVD-AN80"), "Qualcomm Snapdragon 7 Gen 3", 2025, "https://www.honor.com/cn/phones/honor-power/ | https://club.honor.com/cn/thread-29357725-1-1.html"),
    ("phone", "荣耀X70", ("MTN-AN00", "MTN-AN80"), "Qualcomm Snapdragon 6 Gen 4", 2025, "https://www.honor.com/cn/phones/honor-x70/"),
    ("phone", "荣耀X80i", ("LNA-AN00",), "MediaTek Dimensity 6500 Elite", 2026, "https://www.honor.com/cn/phones/honor-x80i/ | https://club.honor.com/cn/thread-30129597-1-1.html"),
    ("phone", "荣耀Play11 Pro", ("LNA-AN00",), "MediaTek Dimensity 6500 Elite", 2026, "https://developer.honor.com/cn/docs/game_center/guides/jieruzhinan/jixing | https://www.honor.com/cn/phones/honor-x80i/ | https://www.ithome.com/0/937/959.htm"),
    ("phone", "荣耀WIN Turbo", ("SER-AN00",), "MediaTek Dimensity 8500 Racing", 2026, "https://www.honor.com/cn/phones/honor-win-turbo/"),
    ("tablet", "荣耀平板 10", ("HEY3-W00",), "Qualcomm Snapdragon 7 Gen 3", 2025, "https://www.honor.com/cn/tablets/honor-pad-10/"),
    ("tablet", "荣耀平板V9", ("ROL-W00",), "MediaTek Dimensity 8350 Ultimate", 2024, "https://www.honor.com/cn/tablets/honor-pad-v9/"),
    ("tablet", "荣耀平板GT", ("ROL-W60",), "MediaTek Dimensity 8350 Ultimate", 2025, "https://www.honor.com/cn/tablets/honor-pad-gt/"),
    ("tablet", "荣耀平板20", ("HEY4-AN00",), "Qualcomm Snapdragon 7 Gen 3", 2026, "https://www.honor.com/cn/tablets/honor-pad-20/ | https://www.honor.com/global/tablets/honor-pad-20/"),
]

processors_file = ROOT / "catalog/processors-curated.tsv"
known_processors = {r["name"] for r in csv.DictReader(processors_file.open(encoding="utf-8"), delimiter="\t")}
ultimate = "MediaTek Dimensity 8350 Ultimate"
if ultimate not in known_processors:
    with processors_file.open("a", encoding="utf-8", newline="") as out:
        out.write("\t".join((ultimate, "Dimensity 8350 Ultimate|天玑8350至尊版", "4 nm", "", "https://www.honor.com/cn/tablets/honor-pad-gt/")) + "\n")
    known_processors.add(ultimate)
for name, aliases, source in (
    ("MediaTek Dimensity 6500 Elite", "Dimensity 6500 Elite|天玑6500 Elite", "https://club.honor.com/cn/thread-30129597-1-1.html"),
    ("MediaTek Dimensity 8500 Racing", "Dimensity 8500 Racing|天玑8500竞速版", "https://www.honor.com/cn/phones/honor-win-turbo/"),
):
    if name not in known_processors:
        with processors_file.open("a", encoding="utf-8", newline="") as out:
            out.write("\t".join((name, aliases, "", "", source)) + "\n")
        known_processors.add(name)

for kind, name, models, soc, year, source in facts:
    assert soc in known_processors, soc
    assert year >= 2018 and source.startswith("https://")
    for model in models:
        matches = [r for r in google_rows if r["Retail Branding"] == "Honor" and r["Marketing Name"] == name and r["Model"] == model]
        assert len(matches) == 1 and matches[0]["Device"], (name, model, matches)

counts = {"phone": 0, "tablet": 0}
for kind in counts:
    target = ROOT / "catalog" / ("phones-2018-curated.tsv" if kind == "phone" else "tablets-2018-curated.tsv")
    existing = {(r["brand"], r["model"], r["device"], r["name"]) for r in csv.DictReader(target.open(encoding="utf-8"), delimiter="\t")}
    with target.open("a", encoding="utf-8", newline="") as out:
        for fact_kind, name, models, soc, year, source in facts:
            if fact_kind != kind:
                continue
            for model in models:
                google = next(r for r in google_rows if r["Retail Branding"] == "Honor" and r["Marketing Name"] == name and r["Model"] == model)
                identity = ("Honor", model, google["Device"], name)
                if identity not in existing:
                    out.write("\t".join((*identity, soc, str(year), source)) + "\n")
                    existing.add(identity)
                    counts[kind] += 1
print(counts)
