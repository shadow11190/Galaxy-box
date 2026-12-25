# Motorola tablet audit, 2026-10-23

This pass follows the requested brand order and starts with Motorola. The
Google Play certified-device rows for `XT2575-1` and `XT2575-3` are exact
matches for `moto pad 60 neo`. Motorola's Taiwan quick-start guide names both
model codes; its 2025 guide and Motorola's product specifications support the
2025 year and MediaTek Dimensity 6300 entry. Both variants are now in the
curated tablet source and generated App asset.

Do not merge other Motorola rows solely by marketing name. The cached Google
list contains rows with `moto g85 5G` as the marketing name but unrelated
model strings such as `motorola edge 40 pro`; similar collisions occur for
Edge 50/60. Motorola's exact regulatory SKU evidence should be used to bind
each model before adding it.

Motorola's Brazil launch announcement distinguishes moto tab g70 Wi-Fi and
LTE, and specifies the shared Helio G90T chipset. Both matching Google
runtime/model rows are now curated as 2022 tablets.

Moto Tab G20's exact Google runtime/model row is now curated as a 2021 tablet.
Motorola's own product page names Helio P22T and Android 11; a contemporary
launch report supplies the year. Lenovo's chipset specification gives the
PowerVR GE8320 GPU. These sources are separate: a published chipset GPU is
not a live GPU reading from the tablet.

Google lists XT2673-1 and XT2673-2 as `moto pad 70`, and XT2675-1 as
`moto pad 70 groove`. Motorola's current product pages distinguish the
Dimensity 6400 and 7400 respectively, with published Mali GPU models.
Contemporary launch reports date both products to 2026. These are catalog
specifications, not a claim that each physical unit's GPU has been measured.

The Google row for `motorola edge 50 pro` with runtime device `eqe` is also
curated as a 2024 Snapdragon 7 Gen 3 phone. Motorola's UK declaration binds
the retail product to the regional SKU `XT2403-2`, but the declaration does
not itself state `Build.DEVICE=eqe`. The SKU is therefore not inserted as a
separate guessed `eqe` row.

The same exact-Google-row method now covers the 2024 Edge 50 Ultra (`ctwo`,
Snapdragon 8s Gen 3), Edge 50 (`tank`, Snapdragon 7 Gen 1 Accelerated Edition),
and Edge 50 Neo (`vienna`, Dimensity 7300). Motorola's 2024 regulatory index
and its own product/specification pages support retail identity and chipset.
The Accelerated Edition remains a separate processor record instead of being
silently flattened into the standard Snapdragon 7 Gen 1.

Sources:

- https://storage.googleapis.com/play_public/supported_devices.csv
- https://zh-asia.support.motorola.com/app/answers/detail/a_id/188866/~/%E5%BF%AB%E9%80%9F%E4%BD%BF%E7%94%A8%E6%89%8B%E5%86%8A-(pdf)---moto-pad-60-neo
- https://www.motorola.in/moto-pad-60-neo/p?skuId=584
- https://en-emea.support.motorola.com/app/answers/detail/a_id/179259/~/uk-psti-soc-xt2403-2-motorola-edge-50-pro
- https://www.motorola.in/smartphones-motorola-edge-50-pro/p?skuId=440
- https://motorolanews.com/br/motorola-retorna-mercado-tablets-lancamento-moto-tab-g70-no-brasil/
- https://www.motorola.in/development-html
- https://www.gsmarena.com/motorola_moto_tab_g20_launched_with_8inch_lcd_helio_p22t_chipset-news-51209.php
- https://psref.lenovo.com/syspool/Sys/PDF/Lenovo_Tablets/Tab_M10_HD_2nd_Gen/Tab_M10_HD_2nd_Gen_Spec.PDF
- https://www.motorola.in/moto-pad-70/p?skuId=724
- https://www.motorola.in/moto-pad-70-groove/p?skuId=719
- https://www.91mobiles.com/hub/moto-pad-70-launched-india-price-specifications/
- https://www.gadgets360.com/tablets/news/moto-pad-70-groove-price-india-launch-availability-specifications-features-11847257
- https://en-emea.support.motorola.com/app/answers/detail/a_id/167829/p/11066
- https://en-us.support.motorola.com/app/answers/detail/a_id/183654/~/motorola-edge-50---specifications
- https://www.motorola.com/we/en/p/phones/motorola-edge/motorola-edge-50-ultra/pmipmgn36m2
- https://www.motorola.com.br/smartphone-motorola-edge-50-neo/p/
