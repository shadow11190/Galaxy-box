# Galaxy Box

Galaxy Box 是以 Samsung Galaxy 手機為主的 Android 硬體資訊工具箱，其他 Android 手機也可使用支援的功能。App 由個人獨立製作，與 Samsung 官方無關。

**目前所有 0.x 版本皆為技術預覽版；正式版將從 1.0.0 開始。** 功能與讀值會因手機、系統版本及權限而不同。

## 作者

Galaxy Box 由個人開發者製作，持續整理手機硬體資訊、電池資料與實用檢測功能。作者的 [酷安個人主頁](https://www.coolapk.com/u/39601996)。

## 下載

- [下載最新版本](https://github.com/shadow11190/Galaxy-box/releases)：最上面的就是最新版，往下是舊版。
- [各版本的更新內容](CHANGELOG.md)

支援 Android 8.0 以上。預覽 APK 使用測試簽章；若安裝時提示無法覆蓋舊版，可能是既有安裝的簽章不同。

## 主要功能

- **裝置與硬體**：查看機型、處理器、記憶體、儲存、螢幕、相機及感測器資訊。
- **溫度監控**：分開顯示 CPU、SoC、GPU 與電池資料，並可查看來源與趨勢。
- **電池**：查看充放電狀態、充電功率趨勢與循環次數。系統有提供循環次數的手機會直接顯示；三星等沒有直接提供的手機，可使用 Shizuku（ADB）讀取裝置支援的循環次數與容量資料。
- **系統版本**：查看本機版本與公開韌體目錄連結。
- **實用工具**：提供硬體檢測、貼膜輔助、桌面小工具、充電通知、浮動監控和效能通知。

設定入口位於各主頁頂部的「關於」左側。介面風格、玻璃、導覽列背景與主題選項已集中於設定面板；另可選擇自訂背景、裁切與背景組合，以及繁簡中／英文和攝氏／華氏顯示。背景圖片保存在 App 私有儲存空間，不會上傳。GIF 裁切採非破壞性的顯示區域設定，以保留動畫。HEIC、AVIF 與部分 SVG 內容是否可解碼仍取決於 Android 版本、裝置解碼器及 AndroidSVG 支援範圍。

無法取得的資料會寫明，不用推測值代替。介面支援液態玻璃與採用開源 [Miuix](https://github.com/compose-miuix-ui/miuix) 元件的 MIUIX 風格；玻璃效果可在設定中切換。

## 隱私

Galaxy Box 沒有帳號、廣告或追蹤，也沒有網路權限，讀到的資料只在手機上處理。詳見[隱私權政策](https://shadow11190.github.io/Galaxy-box/privacy.html)。

## 已知限制

- 部分手機不開放 CPU／GPU 溫度、電池健康度或循環次數；相關欄位可能顯示未知。
- 裝置與處理器資料仍在補齊，少數型號或地區版本可能無法顯示完整市售名稱。
- Shizuku 進階讀取需另外安裝、啟動與授權；部分系統仍可能連線逾時或不提供資料。
- 桌面小工具的更新時間受 Android 系統限制。
- 公開韌體目錄僅供查閱，不代表手機已可收到官方系統更新。
- 簡體中文使用隨 App 附帶的文字與字形對照表，不在畫面切換時執行外部轉換庫；會套用到 App 文字、小工具內容與設定、充電通知及操作朗讀。硬體原始名稱與使用者自訂名稱保留原文。加入小工具前的系統選擇器預覽，在 Android 14 以下依手機系統語言顯示；Android 15 起依 App 內選擇的語言顯示，更改語言後要等系統接受新的預覽才會更新。英文已涵蓋主要頁面的固定文字與常見即時狀態；部分深層診斷值與動態說明仍待逐筆校對。

## 更新日誌

只列有提供 APK 的版本；未單獨發布 APK 的早期開發內容併入 0.6.7。詳見 [更新日誌](CHANGELOG.md)。

## 建置

專案使用 Kotlin 與 Jetpack Compose。需要 JDK 21 以上、Android SDK Platform 37.0 與 Build-Tools 36.0.0；Gradle 由專案內的 wrapper 自動下載。可以用 Android Studio 開啟本目錄，也可以在專案目錄使用命令列（Windows 把 `./gradlew` 換成 `gradlew.bat`）：

```text
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

第一行建立測試用 APK，放在 `app/build/outputs/apk/debug/`；第二行執行單元測試。`assembleRelease` 與 `bundleRelease` 產生沒有簽章的正式版 APK 與 AAB，簽章要用自己的金鑰，金鑰與密碼請放在專案資料夾之外。

## 原始碼與致謝

硬體資料的核對方式、來源與收錄缺口見 [硬體目錄說明](HARDWARE-CATALOG.md)、[SOGI 補錄紀錄](SOGI-CATALOG.md)及 `catalog/` 原始資料。MIUIX 風格的作法見 [MIUIX-IMPLEMENTATION.md](MIUIX-IMPLEMENTATION.md)。

感謝 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)、[Shizuku API](https://github.com/RikkaApps/Shizuku-API) 及其他開源專案。授權與圖示來源見 [第三方聲明](THIRD_PARTY_NOTICES.md)；本專案原創程式碼採 [MIT License](LICENSE)。
