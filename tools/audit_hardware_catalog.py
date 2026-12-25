"""Audit the app's 2018+ phone and tablet catalogues against its cached Play list.

Usage: python tools/audit_hardware_catalog.py [output-directory]
No network access and no changes to app assets. Google Play rows without a
dated device source are candidates, not confirmed missing 2018+ devices.
"""

import csv
import json
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
GENERATED = ROOT / "catalog/generated"
OUTPUT = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "catalog/audits/2026-10-21"
OUTPUT.mkdir(parents=True, exist_ok=True)

TARGETS = [
    "Motorola", "Samsung", "OnePlus", "Sony", "Xiaomi", "Redmi", "POCO",
    "Google Pixel", "Huawei", "HONOR", "realme", "Lenovo", "Nokia",
    "ASUS", "ZTE", "nubia", "REDMAGIC", "Black Shark", "ROG Phone",
    "Razer Phone", "LG", "Nothing", "Fairphone", "Vsmart",
    "SHIFTphone", "Smartisan",
]


def read_tsv(filename, columns):
    folder = ASSETS if (ASSETS / filename).is_file() else GENERATED
    with (folder / filename).open(encoding="utf-8", newline="") as stream:
        for row in csv.reader(stream, delimiter="\t"):
            if not row or row[0].startswith("#"):
                continue
            if len(row) != len(columns):
                raise ValueError(f"{filename}: expected {len(columns)} columns, got {len(row)}: {row}")
            yield dict(zip(columns, row))


def bucket(row):
    brand = row["brand"].strip().casefold()
    name = row["name"].strip().casefold()
    if brand in {"blackshark", "black shark", "shark"} or "black shark" in name:
        return "Black Shark"
    if brand == "redmagic" or "redmagic" in name or "red magic" in name:
        return "REDMAGIC"
    if brand == "nubia":
        return "nubia"
    if "rog phone" in name:
        return "ROG Phone"
    if brand in {"asus", "asustek", "asustek computer inc."}:
        return "ASUS"
    if brand == "razer" and "phone" in name:
        return "Razer Phone"
    if brand == "google" and "pixel" in name:
        return "Google Pixel"
    if brand == "poco" or name.startswith("poco "):
        return "POCO"
    if brand == "redmi" or name.startswith("redmi "):
        return "Redmi"
    if brand == "xiaomi":
        return "Xiaomi"
    if brand in {"lge", "lg", "lg electronics"}:
        return "LG"
    if brand in {"honor", "honour"}:
        return "HONOR"
    if brand in {"realme", "realme techlife"}:
        return "realme"
    if brand in {"shift", "shiftphone"}:
        return "SHIFTphone"
    if brand in {"hmd global", "hmd global oy", "nokia"}:
        return "Nokia"
    if brand == "smartisan" or "smartisan" in name:
        return "Smartisan"
    for key, label in {
        "motorola": "Motorola", "samsung": "Samsung", "sony": "Sony",
        "oneplus": "OnePlus", "huawei": "Huawei", "lenovo": "Lenovo",
        "zte": "ZTE", "nothing": "Nothing", "fairphone": "Fairphone",
        "vsmart": "Vsmart",
    }.items():
        if brand == key:
            return label
    return None


def sku(row):
    return (row["model"].strip().upper(), row["device"].strip().casefold())


def write_tsv(path, fields, rows):
    with path.open("w", encoding="utf-8", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=fields, delimiter="\t", lineterminator="\n")
        writer.writeheader()
        writer.writerows(rows)


phones = list(read_tsv("verified-phones-2018plus.tsv", [
    "brand", "model", "device", "name", "soc", "releaseYear", "source",
]))
tablets = list(read_tsv("verified-tablets-2018plus.tsv", [
    "brand", "model", "device", "name", "soc", "releaseYear", "source",
]))
variants = list(read_tsv("device-variants.tsv", [
    "brand", "model", "device", "name", "soc", "market", "source",
]))
google = list(read_tsv("android-device-names.tsv", [
    "brand", "model", "device", "name",
]))
processors = list(read_tsv("processors.tsv", [
    "name", "vendor", "process", "cpu", "aliases", "sourceIds",
]))

records = {target: {"phones": [], "tablets": [], "variants": [], "google": []} for target in TARGETS}
for table, rows in [("phones", phones), ("tablets", tablets), ("variants", variants), ("google", google)]:
    for row in rows:
        target = bucket(row)
        if target in records:
            records[target][table].append(row)

summary_rows = []
google_candidates = []
field_gaps = []
for target in TARGETS:
    data = records[target]
    dated_phones = data["phones"]
    dated_tablets = data["tablets"]
    dated = dated_phones + dated_tablets
    exact = data["variants"]
    raw = data["google"]
    phone_skus = {sku(r) for r in dated_phones}
    tablet_skus = {sku(r) for r in dated_tablets}
    verified_skus = phone_skus | tablet_skus
    variant_skus = {sku(r) for r in exact}
    raw_skus = {sku(r) for r in raw}
    variant_models = {r["model"].strip().upper() for r in exact}
    raw_models = {r["model"].strip().upper() for r in raw}
    confirmed_markets = {r["name"].strip().casefold() for r in dated}
    summary_rows.append({
        "brand": target,
        "verified2018PhoneSkus": len(phone_skus),
        "verified2018TabletSkus": len(tablet_skus),
        "verified2018AllDeviceSkus": len(verified_skus),
        "verified2018MarketNamesAllDevices": len(confirmed_markets),
        "exactSpecSkusAllYearsOrUnknown": len(variant_skus),
        "googleRowsAllTypesAllYears": len(raw),
        "googleSkusAllTypesAllYears": len(raw_skus),
        "googleSkusWithoutExactSpec": len(raw_skus - variant_skus),
        "googleModelsWithoutAnyExactSpec": len(raw_models - variant_models),
        "googleRowsWithSameModelButDifferentDeviceId": sum(
            sku(r) not in variant_skus and r["model"].strip().upper() in variant_models
            for r in raw
        ),
        "verifiedBlankModel": sum(not r["model"].strip() for r in dated),
        "verifiedBlankDeviceIdentifier": sum(not r["device"].strip() for r in dated),
        "verifiedBlankSoc": sum(not r["soc"].strip() for r in dated),
        "verifiedBlankYear": sum(not r["releaseYear"].strip() for r in dated),
        "verifiedNameEqualsModelOrDeviceForReview": sum(
            r["name"].strip().casefold() in {r["model"].strip().casefold(), r["device"].strip().casefold()}
            for r in dated
        ),
        "verifiedGpuFieldAbsent": len(dated),
    })
    for row in raw:
        if sku(row) not in variant_skus:
            google_candidates.append({
                "targetBrand": target,
                **row,
                "reason": (
                    "Same model has a spec with a different device identifier; do not equate the codenames"
                    if row["model"].strip().upper() in variant_models else
                    "No spec for this exact model; release year and form factor unverified"
                ),
            })
    for kind, group in (("phone", dated_phones), ("tablet", dated_tablets)):
        for row in group:
            missing = []
            for field in ("model", "device", "name", "soc", "releaseYear", "source"):
                if not row[field].strip():
                    missing.append(field)
            if row["name"].strip().casefold() in {row["model"].strip().casefold(), row["device"].strip().casefold()}:
                missing.append("market_name_equals_identifier_review_only")
            missing.append("gpu_not_in_schema")
            field_gaps.append({"targetBrand": target, "deviceType": kind, **row, "gaps": "|".join(missing)})

write_tsv(OUTPUT / "phase1-by-brand.tsv", list(summary_rows[0]), summary_rows)
write_tsv(OUTPUT / "phase1-google-candidates.tsv", [
    "targetBrand", "brand", "model", "device", "name", "reason",
], google_candidates)
write_tsv(OUTPUT / "phase1-verified-field-audit.tsv", [
    "targetBrand", "deviceType", "brand", "model", "device", "name", "soc", "releaseYear", "source", "gaps",
], field_gaps)

process_gaps = Counter("process" for r in processors if not r["process"].strip())
cpu_gaps = Counter("cpu" for r in processors if not r["cpu"].strip())
report = {
    "date": "2026-10-21",
    "requestedLabelCount": 24,
    "actualTargetLabelCount": len(TARGETS),
    "scope": "2018+ phones and tablets; 26 mutually exclusive brand/sub-brand labels",
    "verifiedPhoneRowsAllBrands": len(phones),
    "verifiedTabletRowsAllBrands": len(tablets),
    "verifiedPhoneRowsTargetBrands": sum(len(records[b]["phones"]) for b in TARGETS),
    "verifiedTabletRowsTargetBrands": sum(len(records[b]["tablets"]) for b in TARGETS),
    "verifiedPhoneUniqueTargetSkus": sum(r["verified2018PhoneSkus"] for r in summary_rows),
    "verifiedTabletUniqueTargetSkus": sum(r["verified2018TabletSkus"] for r in summary_rows),
    "verifiedAllDeviceUniqueTargetSkus": sum(r["verified2018AllDeviceSkus"] for r in summary_rows),
    "googleRowsAllBrandsAllTypesAllYears": len(google),
    "googleRowsTargetBrandsAllTypesAllYears": sum(len(records[b]["google"]) for b in TARGETS),
    "targetGoogleRowsWithoutExactModelAndDeviceJoin": len(google_candidates),
    "targetGoogleRowsWithModelSpecButDifferentDeviceId": sum(
        int(r["googleRowsWithSameModelButDifferentDeviceId"]) for r in summary_rows
    ),
    "variantRowsAllBrandsAllYearsOrUnknown": len(variants),
    "processorNamesAllYears": len(processors),
    "processorMissingProcess": process_gaps["process"],
    "processorMissingCpu": cpu_gaps["cpu"],
    "gpuSchema": "No SoC-to-GPU field exists in the current processor or phone catalogue",
    "limits": [
        "Google's public supported_devices.csv contains certified device identities, not an exhaustive catalogue of all released phones and tablets.",
        "Its four columns lack release year, form factor, SoC, and GPU; unmatched rows are candidates, not verified missing 2018+ devices.",
        "Google Device is an identifier and is not automatically a confirmed internal development codename.",
        "A blank GPU cannot be replaced by guessing from a shared or ambiguously named SoC.",
        "Marketing aliases and region variants are not fully represented by a single name per source row.",
    ],
    "byBrand": summary_rows,
}
(OUTPUT / "phase1-summary.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({key: value for key, value in report.items() if key != "byBrand"}, ensure_ascii=False, indent=2))
