# CPU 詳細規格

## CPU：同一流程支援新舊款與各品牌

本機可讀硬體代號優先，其次精確地區型號／無歧義的內部代號規格備援，沿用 HardwareIdentityResolver，不從同名手機跨地區套用晶片。CPU 公開規格與本機頻率、ABI、執行位元、指令旗標分開，沒有增加一般畫面的「辨識依據」列。

CPU 公開規格卡的內容：微架構世代、核心組成、規格核心數、架構、參考公版頻率及快取。只顯示有資料的欄位；逐項來源記錄在 `catalog/` 的資料中。處理器離線目錄供 App 內辨識，不是只對單一機型的特別處理。

- SM8850 / Snapdragon 8 Elite Gen 5：第三代 Oryon，2 Prime + 6 Performance；官方公版頻率與 for Galaxy 本機頻率分列。
- Snapdragon 8 Elite：第二代 Oryon；官方另有 7 核版本，不能對所有共用 SM8750 代號一律宣告 8 核。
- Snapdragon 8 Elite Gen 6 / Extreme Gen 6：依官方已公開核心、頻率及 Flex Cache 填入；官方資料未確認數字世代時，不能由 Gen 6 推成第四代 Oryon。
- 舊款 Kryo／Krait／Cortex、Exynos、Dimensity、Helio、Tensor 等沿用同一份結構化目錄；LineageOS 一致的 CPU、核心數、架構與核心群組可作規格參考，衝突的細項保留空白。
- Arm64／64 位元規格不代表已確認 Armv9 的細分版本；啟用哪些指令仍以 `/proc/cpuinfo` 為準。沒有把截圖中的頻率範圍當成規格或本機量測。

`catalog/cpu-details-curated.tsv` 保存逐筆詳細規格，`tools/build_hardware_catalog.py` 產生同內容的 `CpuSpecData.kt` 與 `catalog/generated/cpu-details.tsv`。`catalog/cpu-detail-coverage.json` 記錄實際涵蓋範圍，並非所有已上市晶片的完整清冊。MediaTek CPU 規格 section 與原始頁 SHA-256 另存 `catalog/mediatek-cpu-detail-review.json`；匯入工具只處理核對的 CPU 規格區塊，不將 Wi-Fi 晶片製程、GPU 頻率等當成 CPU 資料。

官方來源逐列存於資料表，主要包括：

- [Qualcomm Snapdragon 8 Elite Gen 5 product brief](https://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/documents/Snapdragon-8-Elite-Gen-5-product-brief.pdf)
- [Qualcomm Snapdragon 8 Elite product brief](https://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/documents/Snapdragon-8-Elite-Platform-Product-Brief.pdf)
- [Qualcomm Snapdragon 8 Gen 2 product brief](https://www.qualcomm.com/content/dam/qcomm-martech/dm-assets/images/company/news-media/media-center/press-kits/summit-2022/day-1/documents/Snapdragon_8_Gen_2_Product_Brief.pdf)
- [Samsung Exynos](https://semiconductor.samsung.com/processor/mobile-processor/)
- [MediaTek smartphone processors](https://www.mediatek.com/products/smartphones)
- [LineageOS Wiki 固定來源](https://github.com/LineageOS/lineage_wiki/tree/56a157866af6232edf646ae0f3e1b300e509c8e5/_data/devices)

## 在手機上檢查

以 S26 Ultra、S25、舊款 Snapdragon 845／865、Exynos／MediaTek 手機對照實際 SoC 代號與公開規格卡；確認本機 cpufreq 未被公版時脈取代、共用代號沒有錯選細分版本、未讀取指令未填入。離線目錄的資料檢查可用測試與目錄產生器完成。
