# Redmi / POCO catalog batch — 2026-10-24

This is a verified batch, not a claim that all 2018–2026 devices are covered. The Google Play device catalogue was retrieved on 2026-10-20. Every strict phone/tablet row retains its exact Google brand, Build.MODEL, Build.DEVICE, and marketing name. The SoC and release year are checked against the linked Xiaomi product or investor source in each curated row.

| Brand | Strict phone model codes | Strict tablet model codes | All model codes with a chip reference |
| --- | ---: | ---: | ---: |
| Redmi | 26 | 29 | 55 |
| POCO | 25 | 3 | 28 |

Follow-up on 2026-10-24: 14 additional exact Google Play model codes were verified (6 Redmi Note 12/13/14 and 8 POCO X6/X7). The paired marketed SoCs and GPU disclosures were checked against Xiaomi product pages and investor material, and three Ultra-branded Dimensity processor entries were added. `garnet` maps to both Redmi Note 13 Pro 5G and POCO X6 5G; `malachite` maps to both Redmi Note 14 Pro 5G and POCO X7, so brand and exact model code remain necessary. This is still a partial 2018–2026 catalogue, especially for older Redmi Note and POCO X/M/C lines.

This batch added 13 Redmi phone model codes, 12 POCO phone model codes, 22 Redmi tablet model codes, and 2 POCO tablet model codes. It also added Helio G100-Ultra and Snapdragon 6s 4G Gen 2 with their manufacturer-published GPU names. Earlier catalog rows remain intact.

The added Redmi phones cover K60, K60 Pro, K70, K70 Pro, K70 Ultra, K80, K80 Pro, K80 Ultra, K90, K90 Pro Max, Turbo 3, and Turbo 5 Max. The POCO phones cover F2 Pro, F3, F3 GT, F4, F4 GT, F5, F7, F8 Pro, and F8 Ultra. New tablets cover Redmi Pad, Pad SE, Pad SE 8.7, Pad 2, Pad 2 Pro, K Pad, K Pad 2, Pad 2 9.7, POCO Pad M1, and POCO Pad C1, including confirmed regional/model variants. The existing F6, F7 Pro, F7 Ultra, Redmi Note, Pad Pro, and POCO Pad records are retained.

The exact-model lookup now recognizes Xiaomi, Redmi, and POCO retail branding when Android reports Xiaomi as manufacturer and brand. Device-only fallback stays brand-specific: a shared codename such as `zorn`, `vermeer`, `peridot`, or `myron` is insufficient to assign a Redmi or POCO retail name or regional SKU. Runtime SoC reports still take priority over catalog specifications.

Remaining work: Redmi Note, number/A series, older K series, and POCO X/M/C series are not fully checked; some 2026 products and all country/operator editions still need exact model and chipset confirmation. The 2026-10-20 Google list contains 343 distinct Redmi and 98 POCO model strings, but it includes duplicate retail identities and some non-phone products, so it is not a denominator for a coverage percentage. No physical device verification was performed in this batch.

Primary reference examples: [Google Play certified devices](https://storage.googleapis.com/play_public/supported_devices.csv), [Xiaomi 2024 annual report](https://ir.mi.com/system/files-encrypted/nasdaq_kms/assets/2025/04/24/5-27-15/%E8%8B%B1%E6%96%87.pdf), [Redmi Pad 2 specifications](https://www.mi.com/global/product/redmi-pad-2/specs/), [POCO F8 Ultra specifications](https://www.mi.com/uk/product/poco-f8-ultra/specs/), [POCO Pad C1 specifications](https://www.mi.com/co/product/poco-pad-c1/specs/). Exact sources are retained per row in the curated TSV files.

Local verification after the follow-up: catalog generation passed; `testDebugUnitTest` passed 281 tests with zero failures; `lintDebug`, `assembleDebug`, and `assembleDebugAndroidTest` passed. The local debug APK retains the existing `0.7.2` version number; no GitHub release was changed.
