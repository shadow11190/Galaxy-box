"""Export the reviewed Black Shark batch. Unknown facts remain null.

The Google Play device column is an Android identifier, not proof of an
internal development codename. The app's live hardware reports remain primary.
"""

import csv
import json
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "catalog/audits/2026-10-21"
ASSETS = ROOT / "app/src/main/assets"
GENERATED = ROOT / "catalog/generated"
GOOGLE = "https://storage.googleapis.com/play_public/supported_devices.csv"
TABLET_STORE = "https://global.blackshark.com/collections/tablets"

# SoC to GPU is a chipset specification, never a measured local GPU renderer.
CHIPS = {
    "Qualcomm Snapdragon 845": ("Qualcomm", None, "Adreno 630", "https://www.mi.com/blackshark2/specs"),
    "Qualcomm Snapdragon 855": ("Qualcomm", "SM8150", "Adreno 640", "https://www.mi.com/blackshark-game2/specs"),
    "Qualcomm Snapdragon 855+": ("Qualcomm", "SM8150", "Adreno 640", "https://www.qualcomm.com/smartphones/products/8-series/snapdragon-855-plus-and-860-mobile-platform"),
    "Qualcomm Snapdragon 865": ("Qualcomm", "SM8250", "Adreno 650", "https://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/documents/prod_brief_qcom_sd865_5g.pdf"),
    "Qualcomm Snapdragon 870": ("Qualcomm", "SM8250", "Adreno 650", "https://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/documents/prod_brief_qcom_sd870_5g.pdf"),
    "Qualcomm Snapdragon 888": ("Qualcomm", "SM8350", "Adreno 660", "https://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/documents/prod_brief_qcom_sd888_5g_1.pdf"),
    "Qualcomm Snapdragon 888+": ("Qualcomm", "SM8350", "Adreno 660", "https://www.qualcomm.com/news/onq/2021/06/snapdragon-888-leading-premium-android-platform"),
    "Qualcomm Snapdragon 8 Gen 1": ("Qualcomm", "SM8450", "Adreno 730", "https://www.qualcomm.com/smartphones/device-finder/honor-magic4"),
    "Qualcomm Snapdragon 8s Gen 3": ("Qualcomm", "SM8635", "Adreno 735", "https://www.mi.com/ph/support/faq/details/KA-166446/"),
    "MediaTek Helio G85": ("MediaTek", None, "Mali-G52 MC2", "https://www.mediatek.com/products/smartphones/mediatek-helio-g85"),
    "MediaTek Helio G88": ("MediaTek", None, "Mali-G52 MC2", "https://www.mediatek.com/products/smartphones/mediatek-helio-g88"),
    "MediaTek Helio G100": ("MediaTek", None, "Mali-G57 MC2", "https://www.mediatek.com/products/smartphones/mediatek-helio-g100"),
    "MediaTek Helio G200": ("MediaTek", None, "Mali-G57 MC2", "https://www.mediatek.com/products/smartphones/mediatek-helio-g200"),
    "UNISOC T7300": ("UNISOC", "UMS9360", "Mali-G57 MC2", "https://www.unisoc.com/en/product/SmartPhone/T7300"),
}

# Only models with a reviewed, single SoC. Shared marketing names alone do not
# assign a chip, because a model may be reused for a different configuration.
REVIEWED_SOC = {
    "SHARK KLE-A0": ("Qualcomm Snapdragon 865", ["https://www.mi.com/blackshark3s/specs", "https://blackshark.gg/blogs/news/xiaomi-black-shark-3-vs-black-shark-3-pro-what-s-the-difference"]),
    "SHARK PRS-A0": ("Qualcomm Snapdragon 870", ["https://www.mi.com/blackshark4s?product_id=1214000018", "https://blackshark.gg/blogs/news/break-through-the-limits-5-reasons-you-should-be-gaming-on-black-shark-4"]),
}

RELEASE = {
    "AWM-A0": (2018, "https://phonedb.net/index.php?c=xiaomi_black_shark_helo_standard_edition_global_dual_sim_td-lte_128gb_awm-a0__xiaomi_nile&id=14265&m=device"),
    "SKR-A0": (2018, "https://github.com/LineageOS/lineage_wiki/blob/56a157866af6232edf646ae0f3e1b300e509c8e5/_data/devices/shark.yml"),
    "SKR-H0": (2018, "https://github.com/LineageOS/lineage_wiki/blob/56a157866af6232edf646ae0f3e1b300e509c8e5/_data/devices/shark.yml"),
    "SKW-A0": (2019, "https://www.gsmarena.com/black_shark_2_unveiled_with_low_latency_pressure_sensitive_super_amoled_screen-news-36077.php"),
    "SKW-H0": (2019, "https://www.gsmarena.com/black_shark_2_unveiled_with_low_latency_pressure_sensitive_super_amoled_screen-news-36077.php"),
    "DLT-A0": (2019, "https://www.gsmarena.com/black_shark_2_pro_is_now_available_in_europe-news-39552.php"),
    "DLT-H0": (2019, "https://www.gsmarena.com/black_shark_2_pro_is_now_available_in_europe-news-39552.php"),
    "SHARK KLE-H0": (2020, "https://blackshark.gg/blogs/news/xiaomi-black-shark-3-vs-black-shark-3-pro-what-s-the-difference"),
    "SHARK MBU-H0": (2020, "https://blackshark.gg/blogs/news/xiaomi-black-shark-3-vs-black-shark-3-pro-what-s-the-difference"),
    "SHARK PRS-H0": (2021, "https://blackshark.gg/blogs/news/break-through-the-limits-5-reasons-you-should-be-gaming-on-black-shark-4"),
    "SHARK KSR-H0": (2022, "https://blackshark.gg/blogs/press-room/black-shark-releases-the-120w-fast-charging-gaming-flagship-black-shark-4-pro-globally"),
    "SHARK PAR-A0": (2022, "https://blackshark.gg/blogs/press-room/black-shark-launches-the-mobile-gaming-flagship-black-shark-5-series-globally"),
    "SHARK PAR-H0": (2022, "https://blackshark.gg/blogs/press-room/black-shark-launches-the-mobile-gaming-flagship-black-shark-5-series-globally"),
    "SHARK KTUS-H0": (2022, "https://blackshark.gg/blogs/press-room/black-shark-launches-the-mobile-gaming-flagship-black-shark-5-series-globally"),
    "BSG1": (2026, "https://www.gizmochina.com/2026/02/25/xiaomi-black-shark-gaming-tablet-global-price-specs/"),
}


def read_tsv(path):
    with path.open(encoding="utf-8", newline="") as stream:
        if path.name == "device-variants.tsv":
            return [dict(zip(["brand", "model", "device", "name", "soc", "market", "source"], cells))
                    for cells in csv.reader(stream, delimiter="\t") if cells and not cells[0].startswith("#")]
        return list(csv.DictReader(stream, delimiter="\t"))


def distinct(values):
    return list(dict.fromkeys(value for value in values if value))


def sources(value):
    return [part.strip() for part in value.split(" | ") if part.strip()]


def market_name(value):
    return value.replace("_", " ").replace("Black shark", "Black Shark")


def main():
    baseline = read_tsv(OUT / "stage2-blackshark-missing.tsv")
    variants = read_tsv(ASSETS / "device-variants.tsv")
    exact = {}
    for row in variants:
        if row["brand"].casefold() in {"blackshark", "black shark", "shark"}:
            exact.setdefault(row["model"], []).append(row)
    results = []
    for row in baseline:
        model = row["model"]
        app_rows = exact.get(model, [])
        app_names = distinct(market_name(item["name"]) for item in app_rows)
        app_chips = distinct(item["soc"] for item in app_rows)
        chipset = app_chips[0] if len(app_chips) == 1 else None
        spec_sources = distinct(src for item in app_rows for src in sources(item["source"]))
        if not chipset and model in REVIEWED_SOC:
            chipset, spec_sources = REVIEWED_SOC[model]
        chip_data = CHIPS.get(chipset)
        # Google names can contain model placeholders or one shared model with
        # two names. Preserve them as raw evidence and candidate names.
        suggested = [market_name(n) for n in row["market_names_to_verify"].split(" | ") if n]
        reviewed_names = app_names
        release = RELEASE.get(model)
        android_ids = [s for s in row["google_device_identifiers"].split(" | ") if s]
        model_sources = [GOOGLE] if row["google_listed"] == "yes" else []
        model_sources += [s for s in sources(row["sources"]) if s != GOOGLE]
        result = {
            "brand": "Black Shark",
            "device_type": row["device_type_candidate"],
            "codename": "shark" if model in {"SKR-A0", "SKR-H0"} else None,
            "android_device_identifiers": android_ids,
            "market_names": reviewed_names,
            "exact_device_variants": [{"device": item["device"], "name": item["name"],
                "soc": item["soc"], "gpu": CHIPS.get(item["soc"], (None, None, None, None))[2]}
                for item in app_rows],
            "market_name_candidates": [] if app_names else suggested,
            "models": [model],
            "release_year": release[0] if release else None,
            "release_date": None,
            "soc": {"manufacturer": chip_data[0], "market_name": chipset, "hardware_code": chip_data[1]} if chip_data else None,
            "soc_candidates": ["Qualcomm Snapdragon 888", "Qualcomm Snapdragon 888+"] if model == "SHARK KSR-A0" else [],
            "gpu": chip_data[2] if chip_data else None,
            "gpu_is_chipset_spec_not_live_reading": chip_data is not None,
            "app_imported_exact_soc": bool(app_rows) and len(app_chips) == 1,
            "shared_model_or_name_ambiguity": row["shared_model_or_name_ambiguity"] == "yes",
            "fact_sources": {
                "model_and_android_identifier": distinct(model_sources),
                "market_name_and_soc": spec_sources,
                "release_year": [release[1]] if release else [],
                "gpu": [chip_data[3]] if chip_data else [],
                "codename": [RELEASE[model][1]] if model in {"SKR-A0", "SKR-H0"} else [],
            },
            "review_note": row["review_note"],
        }
        if result["soc"] is None:
            assert result["gpu"] is None
        if result["app_imported_exact_soc"]:
            assert result["soc"] is not None
        results.append(result)
    assert len(results) == 27 and len({item["models"][0] for item in results}) == 27
    with (ASSETS / "android-device-names.tsv").open(encoding="utf-8") as stream:
        named_models = {cells[1] for cells in csv.reader(stream, delimiter="\t")
            if len(cells) == 4 and cells[0].casefold() == "blackshark"}
    assert all(item["models"][0] in exact or item["models"][0] in named_models for item in results)
    assert next(r for r in results if r["models"] == ["SHARK KSR-A0"])["soc"] is None
    assert next(r for r in results if r["models"] == ["BSM4"])["soc"] is None
    assert next(r for r in results if r["models"] == ["SHARK PAR-H0"])["gpu"] == "Adreno 650"
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "stage4-blackshark-app-imported.json").write_text(json.dumps(results, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (GENERATED / "blackshark-reviewed.json").write_text(json.dumps(results, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    columns = [key for key in results[0] if key != "fact_sources"] + ["fact_sources"]
    with (OUT / "stage4-blackshark-app-imported.csv").open("w", encoding="utf-8-sig", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=columns)
        writer.writeheader()
        for item in results:
            writer.writerow({key: json.dumps(item[key], ensure_ascii=False) if isinstance(item[key], (list, dict)) else item[key] for key in columns})
    counts = {
        "reviewed_models": len(results),
        "phones": sum(r["device_type"] == "phone" for r in results),
        "tablets": sum(r["device_type"] == "tablet" for r in results),
        "exact_soc_imported": sum(r["app_imported_exact_soc"] for r in results),
        "soc_known_in_export": sum(r["soc"] is not None for r in results),
        "gpu_known_in_export": sum(r["gpu"] is not None for r in results),
        "release_year_known": sum(r["release_year"] is not None for r in results),
        "codename_confirmed": sum(r["codename"] is not None for r in results),
        "unresolved_shared_models": [r["models"][0] for r in results if r["shared_model_or_name_ambiguity"]],
        "models_without_exact_app_soc": [r["models"][0] for r in results if not r["app_imported_exact_soc"]],
    }
    (OUT / "stage4-blackshark-summary.json").write_text(json.dumps(counts, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(counts, ensure_ascii=False))


if __name__ == "__main__":
    main()
