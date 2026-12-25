# Huawei 2018 phone and tablet verification, 2026-10-23

This batch resumes the model audit after the Black Shark pass. Exact Google Play
tuples were cross-checked with Huawei product, support, and launch pages before
being added to `phones-2018-curated.tsv` or `tablets-2018-curated.tsv`.

- Mate 20 Pro: LYA-AL00, LYA-AL10, LYA-TL00, LYA-L09 and LYA-L29; Kirin 980.
  Google's two marketing-name strings for LYA-L29 are retained as separate rows
  for the same model code. LYA-AL00P is a separate Mate 20 RS, also Kirin 980.
  Huawei lists the Chinese model codes explicitly and its Mate 20 Pro specs list
  LYA-L09/L29. The 2018 Huawei launch dates the series and confirms the chipset.
- MediaPad M5 8.4: SHT-AL09 and SHT-W09; Kirin 960.
- MediaPad M5 10.8: CMR-AL09 and CMR-W09; Kirin 960.
- MediaPad M5 Pro: CMR-AL19 and CMR-W19; Kirin 960. Google's exact model/name
  rows supply the AL19 identity; Huawei's M5 range specifies the Pro chipset.
  Huawei's Japan update table independently names CMR-W19. This does not prove
  all regional suffixes share identical firmware.

The MediaPad M5 series was announced in April 2018. Some SKUs launched with
Android 8, then received EMUI 9.1 according to Huawei's Japan update table;
initial OS and final update eligibility must not be conflated.

The Google `Device` values (`HWLYA`, `HWSHT`, `HWCMR09`, `HWCMR`) are runtime
identifiers, not confirmed development codenames. LYA-L0C, MediaPad T5,
MediaPad M5 lite, later Huawei/HONOR series, and additional carrier variants
remain for later exact-SKU review. No completeness claim is made.

Sources:

- https://storage.googleapis.com/play_public/supported_devices.csv
- https://consumer.huawei.com/cn/support/content/zh-cn00757272/
- https://consumer.huawei.com/fi/phones/mate20-pro2/specs/
- https://consumer.huawei.com/hk/press/news/2018/mate20series-globallaunch/
- https://consumer.huawei.com/cn/support/content/zh-cn16040437/
- https://consumer.huawei.com/jp/tablets/mediapad-m5-8/specs/
- https://consumer.huawei.com/sk/tablets/mediapad-m5-10/specs/
- https://consumer.huawei.com/ie/tablets/mediapad-m5-back-up/
- https://consumer.huawei.com/hk/press/news/2018/m5-m5pro-hk/
- https://consumer.huawei.com/jp/support/content/ja-jp00747265/
