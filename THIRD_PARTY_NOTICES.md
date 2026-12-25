# Third-party notices

Galaxy Box's own code is under the MIT License, see `LICENSE`. This file names the work of others that is inside the app or was used to make its data. The licence texts are in `app/src/main/assets/licenses/`; in the app they open under 關於 → 授權原文. `AboutSheetTest` checks that list against the libraries in `app/build.gradle.kts`.

## Libraries in the app

| Component | What it does in the app | Owner and licence | Licence text |
| --- | --- | --- | --- |
| [AndroidX](https://github.com/androidx/androidx): Compose, Material 3, Activity, Core, Lifecycle, Window, DataStore and the parts they need | Interface, layout on foldables, stored settings | The Android Open Source Project, Apache License 2.0 | `AndroidX-Kotlin-Apache-2.0.txt` |
| [Kotlin](https://github.com/JetBrains/kotlin) standard library, [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) | Language runtime | JetBrains s.r.o. and Kotlin Programming Language contributors, Apache License 2.0 | `AndroidX-Kotlin-Apache-2.0.txt` |
| [Miuix](https://github.com/compose-miuix-ui/miuix/tree/v0.9.4) 0.9.4: ui, preference, squircle, icons | The optional MIUIX style | compose-miuix-ui community, Apache License 2.0 | `Miuix-Apache-2.0.txt` |
| [Material Color Utilities](https://github.com/material-foundation/material-color-utilities) in the Kotlin version of [MaterialKolor](https://github.com/jordond/MaterialKolor) 5.0.1 | Colours, used by Miuix | Google LLC, Apache License 2.0; Jordon de Hoog, MIT License | `MaterialKolor-MIT.txt`, `AndroidX-Kotlin-Apache-2.0.txt` |
| [Protocol Buffers](https://github.com/protocolbuffers/protobuf) | File format of the settings, used by DataStore | Google Inc., BSD 3-Clause License | `Protobuf-BSD-3-Clause.txt` |
| [Backdrop](https://github.com/Kyant0/AndroidLiquidGlass/tree/2.0.1) 2.0.1 (AndroidLiquidGlass) | Glass of the navigation, header buttons, settings panel and dialogs | Kyant, Apache License 2.0 | `Backdrop-Apache-2.0.txt` |
| [AndroidSVG](https://github.com/BigBadaboom/androidsvg) 1.4 | Reads SVG files chosen as background | Paul LeBeau, Apache License 2.0 | `AndroidSVG-Apache-2.0.txt` |
| [Shizuku API](https://github.com/RikkaApps/Shizuku-API) 13.1.5: api, provider | Optional read-only access to battery and GPU data | RikkaW, MIT License | `Shizuku-API-MIT.txt` |

All of them are used unmodified. The exact versions of a build come from `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`. Miuix is a community project, not a system library of Xiaomi and not endorsed by Xiaomi.

JUnit, Robolectric and the test libraries of AndroidX are used only for tests and are not in the app.

## Adapted code

**Liquid navigation.** `LiquidNavigation.kt` and the lens in `LiquidLens.kt` originally adapted the optical layering of `LiquidBottomTabs` and the interaction of `DampedDragAnimation` from the catalog of AndroidLiquidGlass by Kyant and contributors, tag 1.0.0, commit `eada9a8600142c1bd6a5c5fc143d06f599cdfaef`, Apache License 2.0. The source headers and `Backdrop-Catalog-NOTICE.txt` name the origin and the changes. The adapted parts stay under Apache License 2.0. No icons, screenshots or videos of the catalog are included.

**Liquidum.** Motion, sizes and colours of the glass follow [Liquidum](https://github.com/mohamedalsamrai/liquidum), a Flutter package that measured UIKit in the iOS 26 simulator. MIT License, Copyright (c) 2026 Mohammed AL-Samarraie, `Liquidum-MIT.txt`. `LiquidPhysics.kt` is a shortened Kotlin port of its springs, soft lens body and press motion; `LiquidControls.kt`, `LiquidLens.kt`, `GlassAppearance.kt` and `AppDesignTokens.kt` use its measured numbers. The package itself is not in the app. No code, artwork or fonts of Apple are included, and the app has no connection with Apple.

## Data

**Device names.** `app/src/main/assets/android-device-names.tsv` holds the brand, model, device and marketing names of Google's public [list of devices supported by Google Play](https://storage.googleapis.com/play_public/supported_devices.csv) ([readable version](https://storage.googleapis.com/play_public/supported_devices.html)). Date, number of rows and SHA-256 of the file used: `catalog/generated/device-catalog-source.json`. The names are facts published by Google and the manufacturers; the MIT License of this project claims no rights to them.

**Models and processors.** Part of the data comes from the [LineageOS Wiki](https://github.com/LineageOS/lineage_wiki), commit `56a157866af6232edf646ae0f3e1b300e509c8e5`, MIT License, Copyright 2016 Tom Johnson, `LineageOS-wiki-MIT.txt`. Name, model, codename, processor and matching CPU details were extracted; full regional model numbers and ambiguous candidates were kept. Each record keeps its source file and the commit address. No installation instructions or scripts of the Wiki are included.

**Specifications.** Other facts come from public pages of Qualcomm, Samsung, MediaTek and other manufacturers. The records with their sources are in `catalog/`; how they are used is described in `HARDWARE-CATALOG.md`, `HARDWARE-SOURCES.md`, `SOC-SOURCES.md` and `GPU-SOURCES.md`. Specifications are shown as references and never replace a value read on the phone.

**Simplified Chinese.** The character table `app/src/main/assets/i18n/zh-CN-chars.json` was produced with [OpenCC4J](https://github.com/houbb/opencc4j) 1.14.0 by houbb, Apache License 2.0, `OpenCC4J-Apache-2.0.txt`. The library itself is not in the app.

## Brand marks

The 32 marks in `app/src/main/res/drawable/brand_*` and `drawable-nodpi/brand_*` come from [Simple Icons](https://github.com/simple-icons/simple-icons), commit `c71c69e3a27e4436936b831c72643e6513b9f49b` (CC0 1.0), or from individually linked logo files on [Wikimedia Commons](https://commons.wikimedia.org/). `branding/BRAND-ASSETS-0.7.0.tsv` lists the source of each mark. The paths of Simple Icons were converted to Android vector drawables, the logos of Wikimedia Commons were saved as transparent PNG files; the app tints them for contrast. Devices of unknown brands show no mark.

## System interfaces

Temperatures are read through the documented interfaces of the Linux kernel: [thermal](https://docs.kernel.org/driver-api/thermal/sysfs-api.html) and [hwmon](https://docs.kernel.org/hwmon/sysfs-interface.html). That Qualcomm's GPU driver reports thousandths of a degree was checked in the [Android kernel source](https://android.googlesource.com/kernel/msm/+/730cf84987cc34f1f0e53cbdd4153a2227563dc7/drivers/gpu/msm/kgsl_pwrctrl.c). No kernel code was copied.

## Trademarks

Samsung, Galaxy, Snapdragon, Adreno, Exynos and all other product names, logos and trademarks belong to their owners. Showing them does not mean endorsement or partnership. Galaxy Box is an independent project and is not connected with Samsung.
