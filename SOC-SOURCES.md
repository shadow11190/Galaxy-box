# SoC 溫度的來源與規則

手機沒有統一的「SoC 溫度」介面。這份文件說明 Galaxy Box 把哪些測點歸入 SoC，以及依據是什麼。

## 規則

1. 驅動標籤明確寫出 SoC 的測點，例如 soc、soc-temp-sensor-1、soc_die_0。不用 thermal_zone 的編號作對應。
2. TSENS 標籤必須有**同來源本機**的 compatible（qcom,tsens-v0_1／v1／v2）或精確的 qcom-tsens／qcom_tsens 驅動，而且是 thermal／hwmon 的毫攝氏來源，才歸入 SoC。只知道是 Qualcomm 手機，或只看到 tsens 這個名稱，都不夠。
3. S26 Ultra 系列：完整型號在目錄的 SM-S9480／B／C／N／Q／U／U1／W／Z 名單內、本機有 Qualcomm 廠商佐證、來源是 thermal、名稱**剛好是 video**、單位是毫攝氏度，才使用 `soc-s26-video-category` 這條對照。它標為**低可信度**，畫面會提示這是「video 影音相關測點、實體位置未確認」。這條規則不套用到其他型號、相機、DDR 或單位不明的測點；名單是同系列的匹配範圍，不是每一款都實測過。
4. 只有本次成功、十秒內、分類允許的溫度才進入摘要。CPU、GPU、電池與保護節點互不替代，也沒有把全部測點平均成「手機溫度」。
5. 「查看 SoC 來源與讀取狀態」列出已辨識的來源、其他未確認的來源與探索紀錄，每個來源保留自己的狀態。點按可以看原始值、路徑、依據與時間，也可以匯出診斷 JSON。

合法的 0°C 會保留；BCL 不換算成攝氏度；用途待確認的 hw-trip 不列入。單位只依來源的定義換算，不看數字大小猜倍率。

公開依據：[Linux TSENS 綁定](https://github.com/torvalds/linux/blob/v6.12/Documentation/devicetree/bindings/thermal/qcom-tsens.yaml)、[TSENS 驅動](https://github.com/torvalds/linux/blob/v6.12/drivers/thermal/qcom/tsens.c)、[thermal sysfs ABI](https://docs.kernel.org/driver-api/thermal/sysfs-api.html)。TSENS 文件把它描述為 Qualcomm SoC 的溫度感測器，驅動會把內部讀值轉成毫攝氏度。

## 尚未確認

- 哪些地區版本與韌體開放讀取 video 與 TSENS，要逐台確認。讀取失敗時顯示實際原因，不用 CPU 或電池溫度補上。
- 測點的實際位置、是否接近晶片中心、是否涵蓋整顆晶片，公開資料都沒有說明。
