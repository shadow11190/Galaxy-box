# HONOR 中國大陸型號核對（2026-10-23）

本批在原有 HONOR 資料上新增 16 筆國行手機記錄、4 筆國行平板記錄；App 目前有 53 筆經核對的 HONOR 手機記錄（51 個不同型號代碼）、15 筆平板記錄（14 個不同代碼），另有 3 筆不在本次 Google 清單中的 Magic9 國行記錄。這些是已核對數，不代表 2018 至 2026-10 的完整產品數。

另外收錄 61 筆「完整型號對照」（59 個不同型號代碼），涵蓋 Magic、數字、X 與 Play 系列的國行版本，包括 Magic3–8、摺疊系列、50–90、300、400、500 Pro、X20–X50 和 Play5／Play8T。這批以 HONOR 官方機型表的型號／名稱和官方產品頁的晶片規格交叉核對；部分較新的摺疊型號參照下方第三方索引核對。它們能供 App 依完整 `Build.MODEL` 顯示名稱與晶片，但 Android `Build.DEVICE` 尚未獨立確認，因此刻意留空，也不計入上段「Google／LineageOS 核對」的手機和平板統計。資料在 `honor-cn-model-only-curated.tsv`，由 `build_hardware_catalog.py` 匯入。

以 [Google Play 裝置清單](https://storage.googleapis.com/play_public/supported_devices.csv) 的完整型號與 Android `Device` 欄位，對照 [HONOR 官方機型適配表](https://developer.honor.com/cn/docs/game_center/guides/jieruzhinan/jixing) 與各產品規格。Google 目錄以 2026-10-20 的本機快照為準。新增記錄的來源保存在 `phones-2018-curated.tsv`、`tablets-2018-curated.tsv` 中，並由 `add-honor-cn-variants.py` 逐筆驗證。

已補的國行例子：HONOR 100／100 Pro、90 GT、Magic6、200／200 Pro、X60／X60 Pro、X70、Power、X80i、Play11 Pro、WIN Turbo，以及平板 10、V9、GT、20。Magic9／Magic9 超能版／Magic9 Pro Max 先前已由官方商城型號和獨立裝置代號來源收錄。

同一型號及 Android 裝置代號可以被不同市售名稱共用。`SER-AN00 / HNSER-M` 同時列為 Power2 與 WIN Turbo，官方規格分別為天璣 8500 Elite 和天璣 8500 競速版；App 不會只憑此代碼猜一款或猜晶片。`LNA-AN00 / HNLNA-M` 同時出現 X80i、Play11 Pro；資料保留兩個名稱候選。更多候選須由本機回報與獨立來源再區分。

另一個共用完整型號是 `CLK-AN00`：HONOR 官方商城將它列為 Play8T／天璣 6080，官方機型表也列出暢玩50 Plus；後者的天璣 6020 由 HONOR 俱樂部回覆及規格站交叉核對。App 同時保留兩個市售名稱，不在缺乏本機晶片訊號時單憑 `CLK-AN00` 選定處理器。`ADT-AN00` 的 X40 GT／競速版亦保留兩個名稱候選，晶片同為驍龍 888。

仍有缺口，尤其是 2018–2020 年國行機型、X／Play／暢玩系列、各種平板 Wi-Fi／5G／柔光版，以及同一完整型號重複用於不同市售包裝的案例。完整型號對照的 `releaseYear` 不是出廠 Android 版本的證據；「支援 Android 9 以後」尚須逐型號以韌體資料確認。原始第三方型號索引可用於找缺口，但僅憑一張清單不能確認發布日期、Android 版本、SoC、GPU 或 `Build.DEVICE`；未驗證的組合不可直接匯入 App。索引：[MobileModels HONOR CN](https://github.com/KHwang9883/MobileModels/blob/master/brands/honor_cn.md)。
