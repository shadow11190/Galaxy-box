# Stage 2 — Black Shark phone and tablet missing list

Date: 2026-10-21. This is an identity-diff worklist, not an App database import.
The machine-readable full list is available as `stage2-blackshark-missing.tsv`,
`.csv`, and `.json`; rerun
`python tools/audit_blackshark_missing.py` to regenerate and validate it.

## Scope and counts

The cached [Google Play supported devices list](https://storage.googleapis.com/play_public/supported_devices.csv)
contains 24 Blackshark rows representing 23 distinct `model` strings: 15 phone
candidate codes and 8 tablet candidate codes. Four 5-series phone codes were
found outside this cached Google slice (`SHARK PAR-A0`, `SHARK PAR-H0`,
`SHARK KTUS-A0`, `SHARK KTUS-H0`), making a 27-code worklist: 19 phone and
8 tablet codes. Seven codes already have exact `device-variants.tsv` entries;
20 do not. Only the two original Black Shark SKR variants are presently in
the App's dated 2018+ verified-device table. That last count reflects a
catalogue gap, not a claim that the other models predate 2018.

The [manufacturer's tablet collection](https://global.blackshark.com/collections/tablets)
currently shows seven commercial tablet names. This does not establish that
all eight Google model codes are distinct products, nor their release years.
`BSM4` appears twice in Google under different device strings (`Pad7_WiFi` and
`Pad_Air7`); it must not be assigned one unqualified name or SoC.

## Stronger checks found this batch

- The original Black Shark 5 manuals identify both `SHARK PAR-A0` and
  `SHARK PAR-H0` as Black Shark 5. The A0 manual is hosted by
  [Trovaprezzi](https://www.trovaprezzi.it/manuali/black_shark_5_256gb.pdf),
  and the H0 manual by [DNS Shop](https://drv.dns-shop.ru/drivers%2FManuals%2FB%2Fblack-shark-5_instrukcia_230604_20022025.pdf).
- The original [Black Shark 5 Pro manual](https://device.report/m/2abf7c84ef4337f73181cb9e701440fc40a7a6cc648177dd48951993eefb20cd.pdf)
  identifies `SHARK KTUS-H0`. The A0-to-5-Pro correspondence still needs a
  manufacturer or regulator source before an exact App record is added.
- A [government-hosted vendor device-support list](https://www.carabinieri.it/docs/default-source/gareappalto/2018/7661515230/verbale-valutazione-offerta-tecnica.pdf?sfvrsn=8c6f2323_2)
  explicitly pairs `AWM-A0` with Black Shark Helo, whereas Google's marketing
  string says `Shark 1S`. This list is corroboration of the model/name pair,
  not a manufacturer specification or release-date source.
- Xiaomi's [Black Shark 5 RS specification](https://www.mi.com/blackshark5rs/specs)
  confirms Snapdragon 888 or 888+ depending on memory configuration. The
  `KSR-A0` model may cover other retail names, so model alone cannot select
  one chip. Xiaomi also has distinct pages for [3S](https://www.mi.com/blackshark3s)
  and [4S](https://www.mi.com/blackshark4s); these product pages do not by
  themselves prove which shared model code a given unit uses.

## Import gate for Stage 3

Before adding a row to the App, verify the exact model/market-name pair,
release year >= 2018, regional aliases, actual device codename, and SoC/GPU
from a model-specific source. A Google `device` field is a reported identifier,
not automatically the internal development codename. Keep conflicting aliases
as alternatives until a local property or other distinguishing signal can
resolve them. No phone or tablet row has been added to the App in this stage.
