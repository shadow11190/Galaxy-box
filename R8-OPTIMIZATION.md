# R8 最佳化建置

Release 啟用程式碼縮減、最佳化、名稱混淆與資源縮減，使用 `proguard-android-optimize.txt`。Debug 保留原本的除錯能力。沒有設定 `android.enableR8.fullMode=false`，所以 R8 以 full mode 執行。Android Gradle Plugin、Kotlin 與 Gradle 的版本見 `build.gradle.kts` 與 `gradle/wrapper/gradle-wrapper.properties`；實際使用的 R8 版本寫在匯出的 mapping 檔頭。

## 保留規則

`app/proguard-rules.pro` 保留 Shizuku 動態啟動的 `DiagnosticUserService` 類別及公開 `Context` 建構子。其他 Binder 覆寫方法與呼叫鏈仍可最佳化；AIDL 交易編號和協議沒有修改。Shizuku 的 BinderContainer Parcelable 規則由依賴的 consumer rules 提供。

AndroidManifest 內的 Application、Activity、Service、Provider、Widget Receiver，以及程式參照的 RemoteViews XML／通知圖示，由 Android 建置工具產生入口保留規則。沒有以 `-keep class ** { *; }` 全部保留，也沒有全域 `-dontwarn`、關閉最佳化或移除應用日誌。

硬體名稱／處理器資料、授權文字等 assets 保留原檔，會逐檔核對 APK。R8 不會直接縮減這些資料檔。

## 建置與簽章

```text
./gradlew :app:assembleRelease    # APK
./gradlew :app:bundleRelease      # 上架用的 AAB
```

沒有提供正式簽章設定時，輸出沒有簽章的檔案。要覆蓋安裝在自己手機上、以 Debug 憑證簽署的版本時，可以明確加上本機選項：

```text
./gradlew :app:assembleRelease -PgalaxyBox.localCompatibleSigning=true
```

這是**程式碼與資源經 R8 縮減、不可除錯，但使用本機 Debug 憑證簽署**的測試檔，不能拿來發布。正式金鑰與密碼放在專案資料夾之外。

## 檢查與限制

打包後檢查：簽章與前版一致、版本、不可除錯、16 KiB 對齊、Manifest 入口、桌面小工具版面、通知圖示及全部 assets。直接檢查最佳化 DEX 中 Shizuku 公開 Context 建構子仍存在；保存 `mapping.txt`、`configuration.txt`、`usage.txt`、`seeds.txt` 和資源縮減報告（若工具輸出）。每次發布都應把該次 mapping 與該 APK 一起存檔，以便還原混淆後的崩潰堆疊。

單元測試是在未混淆的測試類別上執行，驗證原始程式邏輯；它不等於執行過最佳化 APK。沒有連接手機時，仍需在實機確認：啟動／五個分頁、液態玻璃拖曳、硬體與溫度、Shizuku 授權與讀取、充電通知，以及各種小工具／設定／透明背景。體積下降不等於已測得開啟速度或 FPS 提升。

比較體積時，若拿 Debug APK 作對照，差異同時包含 Release 排除了 Debug tooling 等內容，不能全歸因於 R8。

## 官方參考

- [R8 啟用與版本行為](https://developer.android.com/topic/performance/app-optimization/enable-app-optimization)
- [Kotlin 與 AGP／R8 相容表](https://developer.android.com/build/kotlin-support)
- [Shizuku UserService 動態建構子](https://github.com/RikkaApps/Shizuku-API/blob/master/demo/src/main/java/rikka/shizuku/demo/service/UserService.java)
