# Black Shark reviewed batch (2026-10-21)

This batch contains 27 distinct model codes: 19 phones and 8 tablets. It is a
reviewed candidate set, not a claim that all Black Shark products worldwide
have been found. The JSON and CSV have the same 27 records, with null/empty
fields when evidence is insufficient. `android_device_identifiers` are the
Google Play device field; they are not automatically development codenames.

The App has exact model-to-SoC reference rows for 13 codes. Another two shared
codes have a reviewed SoC in the export, but their retail-name choice remains
unresolved and they are not inserted as exact App variants. GPU names in this
export describe the publicly specified SoC, not the live GPU reading. The App
continues to give local hardware reports precedence over catalogue facts.

This batch adds Black Shark 2 (SKW-A0/H0), 2 Pro (DLT-A0/H0), Black Shark 5
(SHARK PAR-A0/H0), Gaming Tablet (BSG1) and Pad SE (BSM2) references. Google
Play ties BSG1 to the Gaming Tablet name; the manufacturer supplies the SoC;
a dated product report supplies 2026. The Pad SE manual ties BSM2 to the
product, while the manufacturer supplies Helio G85. Shared codes BSM4,
SHARK KLE-A0, SHARK KSR-A0, SHARK PAR-A0 and SHARK PRS-A0 retain their
ambiguity in the export. PAR-A0 has a verified Black Shark 5 variant but its
possible High Energy Edition alias still requires disambiguation.

Important source conflict: [Black Shark's global Black Shark 5 page](https://blackshark.gg/pages/specs-blackshark5)
labels Snapdragon 870 with Adreno 660, while [Qualcomm's Snapdragon 870
product brief](https://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/documents/prod_brief_qcom_sd870_5g.pdf)
specifies Adreno 650. The export uses the chip designer's primary specification
for the GPU. Several chipset hardware codes are shared between closely related
SoCs, so a code like SM8150 or SM8250 alone must not determine the market name.

No Black Shark tablet release year except the Gaming Tablet is established in
this batch. `AWM-A0` has a possible Helo mapping, but Google's “Shark 1S” name
conflicts with that mapping. Its SoC and release year remain null until the
exact SKU is independently corroborated. Remaining nulls are intentional.
