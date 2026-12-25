"""Diff Black Shark phone/tablet identities without changing the app catalog.

The cached Google Play list is a candidate baseline, not proof of release date,
form factor, development codename, processor, or GPU. Four additional model
codes have independent public evidence and are kept distinct from that list.
"""

import csv
import json
from collections import defaultdict
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
GENERATED = ROOT / "catalog/generated"
OUT = ROOT / "catalog/audits/2026-10-21"
OUT.mkdir(parents=True, exist_ok=True)

GOOGLE = "https://storage.googleapis.com/play_public/supported_devices.csv"
TABLETS = "https://global.blackshark.com/collections/tablets"
MANUAL_5 = "https://drv.dns-shop.ru/drivers%2FManuals%2FB%2Fblack-shark-5_instrukcia_230604_20022025.pdf"
MANUAL_5_A0 = "https://www.trovaprezzi.it/manuali/black_shark_5_256gb.pdf"
MANUAL_5_PRO = "https://device.report/m/2abf7c84ef4337f73181cb9e701440fc40a7a6cc648177dd48951993eefb20cd.pdf"
MI_5_RS = "https://www.mi.com/blackshark5rs/specs"
MI_3S = "https://www.mi.com/blackshark3s"


def read_tsv(name, fields):
    folder = ASSETS if (ASSETS / name).is_file() else GENERATED
    with (folder / name).open(encoding="utf-8", newline="") as stream:
        for values in csv.reader(stream, delimiter="\t"):
            if not values or values[0].startswith("#"):
                continue
            if len(values) != len(fields):
                raise ValueError(f"{name}: wrong column count: {values}")
            yield dict(zip(fields, values))


def is_blackshark(row):
    brand = row["brand"].strip().casefold()
    return brand in {"blackshark", "black shark", "shark"} or "black shark" in row["name"].casefold()


def distinct(values):
    return " | ".join(dict.fromkeys(value for value in values if value))


# Candidates are not an assertion that one model always has one market name.
# A shared model must remain unresolved until region/other hardware evidence is available.
CANDIDATES = {
    "AWM-A0": ("Black Shark Helo", "phone", "https://www.carabinieri.it/docs/default-source/gareappalto/2018/7661515230/verbale-valutazione-offerta-tecnica.pdf?sfvrsn=8c6f2323_2", "A government-hosted vendor support list links AWM-A0 to Helo; Google calls it Shark 1S."),
    "DLT-A0": ("Black Shark 2 Pro", "phone", "", "Google market name only."),
    "DLT-H0": ("Black Shark 2 Pro", "phone", "", "Google market name only."),
    "SHARK KLE-A0": ("Black Shark 3 | Black Shark 3S", "phone", MI_3S, "Shared model candidate; do not choose 3 versus 3S from this code alone."),
    "SHARK KLE-H0": ("Black Shark 3", "phone", "", "Existing independently verified exact variant."),
    "SHARK KSR-A0": ("Black Shark 4 Pro | Black Shark 4S Pro | Black Shark 5 RS", "phone", MI_5_RS, "Shared-model candidate; 5 RS itself has Snapdragon 888 and 888+ configurations."),
    "SHARK KSR-H0": ("Black Shark 4 Pro", "phone", "", "Existing independently verified exact variant."),
    "SHARK MBU-A0": ("Black Shark 3 Pro", "phone", "", "Candidate based on shared Google device identifier; exact SKU needs verification."),
    "SHARK MBU-H0": ("Black Shark 3 Pro", "phone", "", "Existing independently verified exact variant."),
    "SHARK PRS-A0": ("Black Shark 4 | Black Shark 4S", "phone", "https://www.mi.com/blackshark4s", "Shared-model candidate; do not choose 4 versus 4S from this code alone."),
    "SHARK PRS-H0": ("Black Shark 4", "phone", "", "Existing independently verified exact variant."),
    "SKR-A0": ("Black Shark", "phone", "", "Existing LineageOS-verified original phone."),
    "SKR-H0": ("Black Shark", "phone", "", "Existing LineageOS-verified original phone."),
    "SKW-A0": ("Black Shark 2", "phone", "", "Google market name only."),
    "SKW-H0": ("Black Shark 2", "phone", "", "Google market name only."),
    "BSG1": ("Black Shark Gaming Tablet", "tablet", TABLETS, "Tablet release year and SoC not confirmed."),
    "BSM1": ("Black Shark Pad 7", "tablet", TABLETS, "Tablet release year and SoC not confirmed."),
    "BSM2": ("Black Shark Pad SE", "tablet", TABLETS, "Tablet release year and SoC not confirmed."),
    "BSM3": ("Black Shark Pad 7 Pro", "tablet", TABLETS, "Tablet release year and SoC not confirmed."),
    "BSM4": ("Black Shark Pad 7 WiFi | Black Shark Pad Air 7", "tablet", TABLETS, "Google has two different tablet names under BSM4; exact identity unresolved."),
    "ML1107H": ("Black Shark Pad 6", "tablet", TABLETS, "Tablet release year and SoC not confirmed."),
    "Pad6": ("Black Shark Pad 6", "tablet", TABLETS, "Google has another model code for Pad 6; verify whether same retail product."),
    "Pad_7_Pro_UE": ("Black Shark Pad 7Pro UE", "tablet", TABLETS, "Tablet release year and SoC not confirmed."),
    "SHARK PAR-A0": ("Black Shark 5 | Black Shark 5 High Energy Edition", "phone", MANUAL_5_A0, "Original manufacturer manual links A0 to Black Shark 5; High Energy Edition remains an unresolved product alias."),
    "SHARK PAR-H0": ("Black Shark 5", "phone", MANUAL_5, "Original manufacturer manual identifies this exact model."),
    "SHARK KTUS-A0": ("Black Shark 5 Pro", "phone", "", "Off Google list; exact A0-to-market mapping remains a candidate."),
    "SHARK KTUS-H0": ("Black Shark 5 Pro", "phone", MANUAL_5_PRO, "Existing independently verified exact variant."),
}

OFF_GOOGLE = {"SHARK PAR-A0", "SHARK PAR-H0", "SHARK KTUS-A0", "SHARK KTUS-H0"}

google_rows = defaultdict(list)
for record in read_tsv("android-device-names.tsv", ["brand", "model", "device", "name"]):
    if is_blackshark(record):
        google_rows[record["model"].strip()].append(record)

variants = defaultdict(list)
for record in read_tsv("device-variants.tsv", ["brand", "model", "device", "name", "soc", "market", "source"]):
    if is_blackshark(record):
        variants[record["model"].strip()].append(record)

verified = defaultdict(list)
for filename in ("verified-phones-2018plus.tsv", "verified-tablets-2018plus.tsv"):
    for record in read_tsv(filename, ["brand", "model", "device", "name", "soc", "releaseYear", "source"]):
        if is_blackshark(record):
            verified[record["model"].strip()].append(record)

assert set(google_rows) == set(CANDIDATES) - OFF_GOOGLE, "Google model coverage changed; review candidate mapping"
assert not (OFF_GOOGLE & set(google_rows))
assert set(variants) <= set(CANDIDATES), "Existing exact variant omitted from diff"

rows = []
for model in sorted(CANDIDATES, key=str.casefold):
    names, kind, extra_source, note = CANDIDATES[model]
    raw = google_rows.get(model, [])
    exact = variants.get(model, [])
    dated = verified.get(model, [])
    missing = []
    if not exact:
        missing.extend(["verified_exact_market_name", "verified_soc"])
    if not dated:
        missing.append("verified_2018plus_release_year")
    missing.extend(["confirmed_internal_codename", "gpu_field_not_in_app_schema"])
    ambiguous = " | " in names
    if ambiguous:
        missing.append("shared_model_disambiguation")
    sources = [GOOGLE] if raw else []
    sources.extend(item["source"] for item in exact)
    sources.extend(item["source"] for item in dated)
    if extra_source:
        sources.append(extra_source)
    rows.append({
        "brand": "Black Shark",
        "device_type_candidate": kind,
        "model": model,
        "google_device_identifiers": distinct(item["device"] for item in raw),
        "google_market_names_raw": distinct(item["name"] for item in raw),
        "market_names_to_verify": names,
        "existing_exact_market_name": distinct(item["name"] for item in exact),
        "existing_exact_soc": distinct(item["soc"] for item in exact),
        "verified_release_year": distinct(item["releaseYear"] for item in dated),
        "google_listed": "yes" if raw else "no",
        "shared_model_or_name_ambiguity": "yes" if ambiguous else "no",
        "missing_or_unverified_fields": distinct(missing),
        "sources": distinct(sources),
        "review_note": note,
    })

fields = list(rows[0])
with (OUT / "stage2-blackshark-missing.tsv").open("w", encoding="utf-8", newline="") as stream:
    writer = csv.DictWriter(stream, fieldnames=fields, delimiter="\t", lineterminator="\n")
    writer.writeheader()
    writer.writerows(rows)
with (OUT / "stage2-blackshark-missing.csv").open("w", encoding="utf-8-sig", newline="") as stream:
    writer = csv.DictWriter(stream, fieldnames=fields, lineterminator="\n")
    writer.writeheader()
    writer.writerows(rows)
(OUT / "stage2-blackshark-missing.json").write_text(
    json.dumps(rows, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
)

summary = {
    "as_of": "2026-10-21",
    "brand": "Black Shark",
    "google_raw_rows": sum(map(len, google_rows.values())),
    "google_unique_model_codes": len(google_rows),
    "off_google_candidate_model_codes": len(OFF_GOOGLE),
    "candidate_model_codes_total": len(rows),
    "phone_model_codes": sum(row["device_type_candidate"] == "phone" for row in rows),
    "tablet_model_codes": sum(row["device_type_candidate"] == "tablet" for row in rows),
    "already_exact_in_app": sum(bool(variants.get(row["model"])) for row in rows),
    "without_exact_in_app": sum(not variants.get(row["model"]) for row in rows),
    "verified_2018plus_in_app": sum(bool(verified.get(row["model"])) for row in rows),
    "ambiguous_model_codes": [row["model"] for row in rows if row["shared_model_or_name_ambiguity"] == "yes"],
    "limits": [
        "This is a candidate inventory, not a claim of exhaustive commercial products or release dates.",
        "Google Device is not automatically a confirmed internal development codename.",
        "A shared model or retail name is not enough to infer an exact SoC/GPU for every region or configuration.",
        "Tablets remain candidates until their release year and model-to-product relationship are verified.",
        "No app database rows were added in Stage 2.",
    ],
}
(OUT / "stage2-blackshark-summary.json").write_text(
    json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
)
print(json.dumps(summary, ensure_ascii=False, indent=2))
