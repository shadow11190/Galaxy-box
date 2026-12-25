# Black Shark App import review, 2026-10-21

The 27 model codes in the stage 2 baseline were checked against the cached
Google Play list, exact manufacturer/retailer/regulatory/LineageOS evidence,
and the built App assets. They cover 19 phone and 8 tablet codes. All 27 have
an in-App name path or exact variant, and the detailed JSON is kept as
`catalog/generated/blackshark-reviewed.json` for audit. This is not a claim
that every Black Shark product worldwide has been found or physically tested.

23 codes have one imported exact SoC and published GPU specification. BSM4
has two device identifiers: `Pad7_WiFi` resolves to Pad 7 Wi-Fi/Helio G88,
whereas `Pad_Air7` resolves to Pad Air 7/Helio G200. If the device identifier
is absent or differs, the App retains both names and leaves the SoC unknown.
The published GPU model is displayed separately from the live GL renderer.

`SHARK KSR-A0` maps to multiple candidate marketing products with different
SoCs. `SHARK KLE-A0` and `SHARK PRS-A0` each have two candidate retail names
but a single common SoC. `SHARK PAR-A0` has a verified Black Shark 5 identity,
while a possible High Energy Edition alias remains unverified. These shared
codes never choose a retail name or conflicting SoC by arbitrary ordering.

`ML1107H` and `Pad6` are in the Google list as Pad 6. Independent benchmarks
report Tiger T616 for the Pad 6 product, but we have not found a source binding
both exact model codes directly to that SoC. The App displays Black Shark Pad 6
and keeps the exact-code SoC/GPU unknown. Most tablet release years and
non-LineageOS development codenames likewise remain unknown. The Android
`Build.DEVICE` identifier is recorded separately from a proven development
codename.

The manufacturer Black Shark 5 page associates Snapdragon 870 with Adreno 660,
whereas Qualcomm's Snapdragon 870 product brief specifies Adreno 650. The App
uses Qualcomm's chipset GPU specification and leaves the actual renderer to
the device's live GL report. Sources for each exact variant and chipset are in
`catalog/independently-verified-variants.tsv`,
`catalog/gpu-specs-curated.tsv` and the exported JSON.
