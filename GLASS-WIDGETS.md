# 液態玻璃與桌面小工具

版本不寫在這裡，以建置檔為準：Android Gradle Plugin 與 Kotlin 見 `build.gradle.kts`，Gradle 見 `gradle/wrapper/gradle-wrapper.properties`，SDK 與函式庫見 `app/build.gradle.kts`。玻璃使用 `io.github.kyant0:backdrop`（Kyant、Apache-2.0），固定版本。R8 的保留規則見 R8-OPTIMIZATION.md。

## 桌面小工具（0.7.5 之後重做）

### 一整組大小

| 名稱 | 預設格數 | 內容（自動） |
| --- | --- | --- |
| 迷你 `SINGLE` | 1 × 1 | 電量圓環、電池溫度 |
| 小型 `BATTERY` | 2 × 2 | 再加記憶體、儲存空間、CPU、流量、已開機時間 |
| 橫條 `ROW` | 4 × 1 | 同上，排成一到兩列 |
| 中型 `RESOURCES` | 4 × 2 | 同上，加明細與已連線裝置 |
| 大型 `OVERVIEW` | 4 × 3 | 同上，加時鐘、日期、機型 |
| 寬版 `WIDE` | 5 × 2 | 同大型，適合五欄桌面 |
| 藍牙電量 `STRIP` | 5 × 1 | 手機與已連線耳機、手錶；沒有裝置時說明原因並改顯示手機數值 |

格數只是加入時的大小。同樣 4 × 2，不同桌面給的空間從 245 × 115 dp 到 624 × 276 dp 都有，摺疊手機展開後還會更寬，所以版面**只看實際拿到的寬高**，不看格數。桌面最多可放大到 1000 × 600 dp（`maxResizeWidth`、`maxResizeHeight`），測試也排到這個範圍。原有三款與寬版、藍牙條的 Provider 類別名稱沒有變，已放在桌面的小工具會沿用。

### 版面如何決定

- `WidgetLayoutPlan.kt` 是純計算，不碰 Android 畫面。它用真正量到的文字寬高試過「圓環旁邊放清單」「圓環在上、清單在下」「幾個圓環並排」「直式大版」「只有圓環」「不用圓環的格線」等排法，選出內容最多、字又夠舒服的一種。空間變大時先多放一項，不是只把字放大；空著的角落會扣分，所以大尺寸會用並排的圓環或帶圖示的小圓圈把版面填滿。
- 圓角會切到文字，尤其是很矮的小工具。每一種大小都會確認最靠角落的字離圓弧至少 2.5 dp，不夠時把內容往內縮或往中間移。
- 寬度 120 dp 以上一定有更新按鈕，數值不能把它擠掉；更窄的只有夠高時才放得下按鈕，其餘點一下開啟 App。
- 取樣時間一定帶日期，因為小工具停止更新時，昨天的數值看起來會像今天的。110 × 130 dp 以上的自動版面一定看得到取樣時間，寧可少放一項數值；一行放不下時，日期和時刻分成兩行。更小的尺寸由螢幕閱讀器唸出來。自選內容時以數值優先。
- 字放不下就先換短名稱，再減少項目，不會縮成看不清，也不會截斷。使用者自選的項目優先保留。
- 系統字體最多照 1.6 倍計算；放不下時才逐級降回，換取不漏項目。
- `WidgetSizes.kt`：Android 12 以上一次交給桌面最多 16 種大小，由桌面依當下尺寸挑（縮放、旋轉、展開時不必等 App）。較舊版本交直向、橫向各一種；桌面沒有回報大小、回報不合理的數字，或系統不接受整組大小時也是如此。
- `WidgetRenderer.kt` 把排好的結果填進 RemoteViews。圓環、進度條、圖示都是向量，由桌面自己畫，不再傳大張點陣圖。

### 玻璃外觀

任何 Android 版本的小工具都**不能**模糊或折射桌布，所以這是靜態玻璃：一層很淡的底、柔光、兩個對角的亮邊。

- 邊線與亮邊都是 drawable，由桌面依自己的密度、縮放與圓角來畫，並往內、往直線段淡出。桌面用別的圓角裁切時，不會剩下斷掉的白色毛邊；`WidgetFringeTest` 以 12 到 36 dp 的外來圓角、不同密度與縮放檢查。
- 預設沒有底色。濃淡依 `WallpaperManager.getWallpaperColors` 給的主色決定，讓數值在這些顏色上至少有 5 : 1、名稱與時間等小字至少有 4.5 : 1 的對比，玻璃上緣的柔光也算在內；系統沒有提供時（Android 8.0、部分桌布）以一般照片估算。Android 只給整張桌布的主色，不會告訴 App 小工具正後方是什麼，極端花俏的桌布仍可能有局部不夠清楚的地方。
- 選了顏色仍是透明的彩色玻璃；桌布會吃掉文字時才加濃、加深或變淡（至少 4.5 : 1）。
- 深淺預設「自動」，依桌布決定，並在白字與深字之間選玻璃能保持較透、較接近原色的一種。也可以改成「跟隨系統」（跟著手機的深色模式）、「深色」或「淺色」。
- 「無背景」完全不畫底、亮邊與陰影；不透明度 0 相同。由玻璃換成無背景時，`RemoteViews.reapply` 也會清掉舊的圖層。
- 顏色集中在 `widget_colors.xml` 與 `WidgetGlassTokens`，沒有寫死在各個版面。
- 圓角使用 Android 12 的系統值 `system_app_widget_background_radius`，較舊版本為固定值。

### 設定

- `WidgetEditor.kt`：上方是即時預覽（就是桌面會拿到的那份 RemoteViews），可切換各種大小與深淺底色；下方是外觀、顏色、顯示內容、點擊動作。
- 顯示內容預設「自動」，可改「自選」。第一次改自選時，會以目前畫面上顯示的項目開始。
- 每個小工具依 ID 分開存；取消不會儲存。`WidgetSettings.decode` 會把 0.7.5 以前的設定換算過來：沒改過的顏色變成新的透明玻璃，自己選過的顏色、項目、點擊動作保留；原本選純色背景的，底色與重點色照舊。
- 沒有藍牙權限時，放得下裝置的小工具會多一格「藍牙電量 · 點此允許」，點了直接詢問權限。明確拒絕後，自動模式不再詢問；自選「已連線裝置」與藍牙電量小工具仍會說明原因，自選的沒有裝置時顯示「—」。`ConnectedBatteryReader` 以 `AccessoryStatus` 區分原因：未允許、已拒絕、藍牙關閉、不支援、讀取失敗、沒有裝置。
- 點擊動作是「開啟 App」時，點數值會直接到 App 對應的分頁與硬體分類（`MainActivity.EXTRA_PAGE`，寫法同 `ToolboxRoute.savedKey()`）。小工具設定自成一個畫面，關閉後回到原來的地方。
- 有未儲存的變更時，離開前會先詢問。摺疊、展開、旋轉、分割畫面都保留還沒儲存的選擇。寬度 600 dp 以上時預覽在左、設定在右，各佔一半，中間留給摺痕。
- 換手機時，備份只帶走 `widget_settings_v1.xml`。新手機上小工具的編號不同，`WidgetSettingsStore` 先把帶來的設定放在一旁，等 Android 以 `onRestored` 說出新舊編號才套用，才不會套到編號碰巧相同的別款小工具。
- 桌面長按小工具可重新設定，也可由 App 總覽的「桌面小工具」加入或修改。

### 資料與更新

- 數值全部來自既有的 `HardwareRepository`、`TrafficStats` 與 `ConnectedBatteryReader`。讀不到就顯示「—」，不會用 0 代替，也不畫進度。整次讀取失敗時保留上一次的數值與時間，並寫「更新失敗」。
- 排程仍是系統的 30 分鐘（可能延後），沒有前景服務、精確鬧鐘或背景輪詢。系統會分別通知每一種小工具，只有第一次會讀手機，其餘沿用同一份數值，時間也就一致。小工具用不到 GPU 資料，所以不掃描 GPU。
- ↻ 會先用上次的數值顯示轉圈，讀完再更新；讀取期間重複點按不會再排一次。上次的數值存在不備份的資料夾（`LastValues`），程序被系統結束過也能立刻回應；最後一個同款小工具移除時一併刪除。
- App 佔滿螢幕時看不到桌面，所以只在打開與離開時更新小工具；分割畫面時約每 30 秒更新。
- 總覽的「桌面小工具」與小工具設定會說明停止更新的原因：背景使用被限制，或三星手機讓久未開啟的 App 休眠（附「永不休眠」清單的按鈕，依三星開發者文件，尚未在實機確認）。
- 改變大小時沿用一分鐘內的數值，不重新讀硬體。只有放得下裝置的小工具才會詢問藍牙。
- 更換系統語言會立刻重畫（`LOCALE_CHANGED` 廣播）。更換時區或 12／24 小時制也會（`TIMEZONE_CHANGED`、`TIME_SET`），取樣時間才會和旁邊的時鐘一致；只是校正時間時不重畫。桌布、字體大小、顯示大小在 App 的程序醒著時幾秒內跟著變；程序不在或被系統凍結時，任何一個小工具更新、點任何一個 ↻、或打開 App，全部小工具就一起換好。不為此常駐背景。
- 這段時間裡從深色桌布換成很亮的桌布，小工具還是白字。支援 `RemoteViews.setLightBackgroundLayoutId` 的桌面會自己先換成 `widget_glass_veiled`（玻璃後面多一層深色底），白字仍看得清楚，等下一次更新再換成深色字。沒有背景（完全透明）的小工具不加底。三星 One UI 桌面是否支援尚未在實機確認。
- 溫度單位、語言在 App 設定裡切換後，已加入的小工具會一起更新；Android 15 以上系統小工具清單裡的預覽也會。
- 時鐘是 TextClock，由桌面自己走，不會喚醒 App。Android 12 以上更新時沿用同一個時鐘（`addStableView`），新的時鐘一建立就先寫好時間。否則桌面正在重建時剛好收到更新，時鐘偶爾會空白，直到離開桌面再回來。
- 上午／下午的位置依系統語言，例如「上午6:20」與「6:20 AM」。

### 選單預覽圖

`res/drawable*/widget_picture_*.webp` 是用真正的小工具畫出來的（數值為示範）。改了版面之後，設定環境變數 `UPDATE_WIDGET_PICTURES=true` 執行一次 `WidgetPickerPictureTest` 就會重畫；平常這個測試會檢查圖片是否還和實際一致。Android 15 以上改由 `WidgetPreviews.kt` 提供真的小工具（這支手機的數值、純色背景），更新 App 或切換 App 語言後各交一次；「藍牙電量」用示範裝置，不放使用者的裝置名稱。系統不收時，仍顯示圖片，下次開啟 App 再試。

名稱、說明與圖片依系統語言：繁體中文放 `-zh-rTW`（香港、澳門也適用），簡體中文放 `-zh-rCN`，其他語言一律英文。

鎖定畫面：Android 16 起，沒有排除的小工具可能被放到鎖定畫面。藍牙裝置名稱不適合在未解鎖時顯示，所以 `res/xml-v36` 的七個檔案加了 `not_keyguard`，其他內容必須和 `res/xml` 相同（有測試檢查）。

名稱資料夾不要用 `-zh`：Android 會把它當成簡體，台灣的手機對不到。

### 測試與限制

- `WidgetArrangementTest` 試算數千種尺寸，`WidgetEverySizeTest` 以真正的字體排出數百種尺寸（繁中、英文、簡中、由右至左的系統，字體 1 至 1.6 倍），檢查文字沒有被截斷、重疊、超出或碰到圓角。`WidgetEditorTest` 檢查設定畫面的行為、翻譯與大字體。`WidgetRenderingTest` 與 `WidgetGlassRenderingTest` 另在 Android 8.0、14、16 的系統程式碼上建立所有版面。`WidgetFringeTest`、`WidgetFringeSizesTest` 量測其他桌面的圓角、解析度與縮放下玻璃邊緣有沒有殘留亮邊，`WidgetDensityTest` 檢查各種解析度下的內容。`WidgetWideSheetTest` 畫出寬摺疊機與平板的版面供人工檢視。
- `WidgetTapTest`、`WidgetPermissionTest`、`WidgetUpdateTest`、`WidgetRestoreTest` 檢查點擊、權限、更新與換手機；`WidgetEditorScreenTest` 檢查離開前的詢問、摺疊與各種視窗。
- 這些都不是手機截圖。Samsung One UI 及其他廠牌的桌面仍需實機確認。

官方依據：

- https://developer.android.com/develop/ui/views/appwidgets/layouts
- https://developer.android.com/develop/ui/views/appwidgets/enhance
- https://developer.android.com/develop/ui/views/appwidgets/configuration
- https://developer.android.com/reference/android/widget/RemoteViews
- https://developer.android.com/reference/android/net/TrafficStats

## App 內的液態玻璃

只有浮在畫面上的部分是玻璃：導覽列、右上角按鈕、設定面板與對話框。資訊卡維持實色，玻璃裡面也不再放玻璃。作法寫在各檔案的說明：

- `GlassCompatibility.kt`：什麼情況用哪一種畫法。
- `NavigationGlassSurface.kt`：玻璃的材質；`GlassAppearance.kt`：依後方畫面決定深淺。
- `LiquidNavigation.kt` 與 `NavigationMotion.kt`：導覽列與選取泡泡。點按、拖曳、取消與由右至左的版面共用同一個位置，放開後才切換一次頁面。
- `LiquidLens.kt`：放大鏡。`LiquidPhysics.kt`：按壓與回彈。`LiquidControls.kt`：開關、滑桿與分段選擇。

改編自哪些專案、改了什麼，見 THIRD_PARTY_NOTICES.md 與 `app/src/main/assets/licenses/Backdrop-Catalog-NOTICE.txt`。

### 測試與限制

- Windows 上的 Robolectric 不支援 AGSL 子著色器的 `eval`（[robolectric #9691](https://github.com/robolectric/robolectric/issues/9691)），本機測試看不到 Android 13 以上的折射畫法，只能檢查版面、動畫座標、語意與其他畫法。折射的樣子要用裝置測試（`GlassDeviceTest`、`GlassSamplingDeviceTest`）或在手機上看。
- 流暢度的量法見 NAVIGATION-PERFORMANCE.md。
