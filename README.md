<picture>
  <source media="(prefers-reduced-motion: reduce)" srcset="./docs/media/skyline.webp">
  <img src="./docs/media/skyline.svg" width="100%" alt="Aulama TV · Android TV 與 Google TV">
</picture>

**Aulama TV** 是一款用遙控器操作的直播播放器。按上下鍵轉台，按 OK 看下一節節目，長按 OK 就能換線或調整播放設定。家人只想看電視時，播放器可以自己挑選線路，並記住這部電視上哪些組合播得穩。

[下載 3.0.1 通用版 APK](https://github.com/siumiu1968/Aulama_TV/releases/download/v3.0.1/mytv-android-tv-3.0.1-all-sdk21.apk)　·　[其他架構與版本](https://github.com/siumiu1968/Aulama_TV/releases)　·　[遙控器指南](#遙控器指南)　·　[播放技術](#播放技術)

## 用遙控器走一遍

<a href="https://raw.githubusercontent.com/siumiu1968/Aulama_TV/main/docs/media/remote.mp4">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="./docs/media/channels.webp">
    <img src="./docs/media/remote.webp" width="100%" alt="實際操作錄影，從頻道選單打開節目表，再轉台並調整設定。按圖開啟 MP4。">
  </picture>
</a>

**[觀看完整操作影片 · 720p MP4](https://raw.githubusercontent.com/siumiu1968/Aulama_TV/main/docs/media/remote.mp4)**

影片在 Android TV 模擬器錄製。先看開場動畫，再用方向鍵瀏覽頻道、查看稍後節目，最後打開設定，試試開關音效。片中的風景動畫、頻道和節目表都是示範素材。

## 安裝與登入

支援 Android 5.0（API 21）或以上的 Android TV 和 Google TV。下載 APK 後，在電視的檔案管理器開啟，按畫面提示安裝。使用舊版正式版的用戶可直接覆蓋安裝，保留本機設定。

| 電視系統 | 下載 3.0.1 |
| --- | --- |
| 不確定系統架構 | [通用版](https://github.com/siumiu1968/Aulama_TV/releases/download/v3.0.1/mytv-android-tv-3.0.1-all-sdk21.apk) |
| 64 位元 ARM | [arm64-v8a](https://github.com/siumiu1968/Aulama_TV/releases/download/v3.0.1/mytv-android-tv-3.0.1-arm64-v8a-sdk21.apk) |
| 32 位元 ARM | [armeabi-v7a](https://github.com/siumiu1968/Aulama_TV/releases/download/v3.0.1/mytv-android-tv-3.0.1-armeabi-v7a-sdk21.apk) |

**日後有新版本時**，開啟 App 會顯示更新卡片。按上下鍵捲動更新說明，按左右鍵選「立即更新」或「稍後」。下載並驗證完成後，Android 系統安裝器會請你確認安裝。若只想收到簡短通知，可在「設定 → 更新」關閉「開啟時顯示更新卡片」。

**訪客模式**可直接播放、收藏頻道及管理本機清單。想在其他裝置沿用收藏和自訂來源，可在「設定 → Aulama ID」用手機掃碼配對。

**中轉線路只供獲授權的指定 Aulama ID 使用。** 一般登入不會自動取得中轉權限。訪客和未獲授權的帳戶使用直連。可用的中轉地區和來源以帳戶權限及當下服務狀態為準。

## 遙控器指南

| 想做的事 | 怎樣按 |
| --- | --- |
| 轉台 | 播放時按上、下鍵，也可以用數字鍵輸入台號。 |
| 找頻道 | 按 OK 打開頻道選單。向左選分類，向右回到頻道，再按 OK 播放。 |
| 看下一節節目 | 在頻道列表向右展開節目表。選擇未開始且可預約的節目，設定提醒。 |
| 收藏頻道 | 在頻道列表長按 OK，之後可在「我的收藏」找到。 |
| 快速換線（開發版） | 直播時短按左、右鍵，切換至上一條或下一條線路。卡片上的「線路 2/5」表示目前使用五條線路中的第二條。長按左鍵開啟節目表，長按右鍵查看線路。 |
| 換線或調整畫面 | 播放時長按 OK 或按選單鍵，打開「切換線路」、「播放控制」或「畫面比例」。 |
| 關閉音效 | 進入「設定 → 一般」，分別調整「開場音效」和「操作音效」。 |

| 查看節目時間 | 調整播放方式 |
| :---: | :---: |
| ![頻道旁的節目表](./docs/media/guide.webp) | ![設定中的播放選項](./docs/media/playback.webp) |

要使用自己的清單，可在「設定 → 頻道」新增 M3U 或 TVBox 直播源，再到「設定 → 節目」加入 XMLTV 或 XMLTV.GZ 節目單。手機和電視連上同一個區域網絡後，可掃描新增頁面的 QR Code，在手機輸入資料。

## 播放技術

### 開台時，先查這部電視的播放紀錄

同一個頻道可能有幾個來源，每個來源又可能有多種連接方式。自動模式會參考近期成功出畫、持續播放時間、失敗及停頓紀錄來排序。曾經穩定播放的 1080p 來源，有機會排在經常停頓的 4K 來源前面。

- **分開記錄網絡環境。** 本機按 Wi-Fi、有線網絡、流動網絡和 VPN 等類型區分紀錄。分類過程不儲存 Wi-Fi 名稱或 IP，因此兩個不同的 Wi-Fi 仍屬同一類型。
- **區分直連與中轉。** 同一來源經不同地區中轉時各有紀錄。某個地區失敗，不會直接把其他地區視為失效。舊紀錄的影響會隨時間減弱。
- **限制探測流量。** 需要檢查候選來源時，探測器最多同時執行兩個檢查。它會辨認錯誤頁面、讀取 HLS 清單並檢查片段，避免同時完整播放多條流。
- **尊重手動選擇。** 想指定來源時，可從「切換線路」選擇。畫面會區分偏好的連接方式和目前實際使用的線路。

### 播放後，持續量度收到多少可播放內容

連線很快也可能播幾秒就停。假設一段 24 秒的觀察時間內，畫面實際播放了 21 秒，緩衝由 6 秒跌至 1 秒，這段時間只補進了 16 秒影片。即使某一刻下載速度很高，整段的供應率仍只有約 67%。

```text
收到的影片秒數 ≈ 觀察時間 − 停頓時間 ＋ 期末緩衝 − 期初緩衝
持續供應率 ≈ 收到的影片秒數 ÷ 觀察時間
```

播放器直接讀取 Media3 或 IJK 的緩衝狀態，無需另開一條影片測速。一般用 24 秒觀察，供應嚴重不足而且已經長時間停頓時，最快約 12 秒便可判斷。只有供應率偏低、緩衝見底，並同時出現持續消耗或實際停頓，才會降低這條線路的評價。這樣可以容許直播伺服器分批送出片段。

### Media3 如何動態調整緩衝

開台和播放途中使用不同門檻。正常開台先沿用原本的首播設定。出畫並開始播放後，才按每段影片的長度與下載耗時調節預留量。

| 觀察到的情況 | 播放器的反應 |
| --- | --- |
| 一段 2 秒影片用了 1.8 秒下載 | 記下一次慢速樣本，暫時維持原設定。 |
| 連續兩段下載耗時都達片長的 90%，或播放中重新緩衝 | 一般裝置把補充緩衝的上下限各增加 4 秒，額外預留最多 8 秒。低記憶體裝置最多額外預留 2 秒。 |
| 連續收到至少 45 秒影片，每段下載耗時不超過片長的 70% | 收回一級預留量，直到回到原有設定。 |
| 已經達到原本的恢復播放條件 | 視可用直播延遲決定是否多等一點，額外等候最多約 1 秒。 |

調整時會保留已下載的內容，毋須重開播放器。預留量是播放器願意接收的上限，實際能儲起多少仍取決於來源已經發佈的片段。若來源長期送得比播放慢，緩衝只能暫時吸收落差。

### 分辨網絡斷流和解碼停格

**有聲音、畫面卻停住**時，單看播放時間可能以為一切正常。播放器會一併觀察首幀、畫面輸出、播放時鐘、緩衝和音訊供應。符合異常條件時，自動模式可嘗試同一來源的其他播放器或解碼方式，再按情況切換後備來源。

- Media3 使用 ExoPlayer，支援裝置解碼器回退。IJK 提供另一條播放路徑，部分非 4K 來源可使用軟件解碼。可選方式取決於系統版本、畫質和裝置能力。
- 中轉 HLS 清單若長時間沒有新片段，緩衝又持續下降，播放器可提前準備後備線路。原線恢復時會取消不必要的切換。
- 開場標誌使用預先製作的透明動畫，讓影片解碼器可以準備直播。Android 9 起優先使用動畫 WebP，較舊的系統使用同一動畫的預製影格。

## 開發與授權

使用 JDK 17 和 Android SDK。電視介面以 Kotlin、Jetpack Compose 製作。以下指令只建置電視版及執行相關單元測試。

```sh
./gradlew :tv:assembleDebug :tv:testDebugUnitTest :core:data:testDebugUnitTest
```

可從[選線紀錄](./tv/src/main/java/top/yogiczy/mytv/tv/ui/utils/IptvRouteHealthStore.kt)、[來源探測](./tv/src/main/java/top/yogiczy/mytv/tv/ui/utils/IptvRouteProbe.kt)、[供應率量度](./tv/src/main/java/top/yogiczy/mytv/tv/ui/utils/LiveSupplyMeter.kt)和[動態緩衝](./tv/src/main/java/top/yogiczy/mytv/tv/ui/screens/videoplayer/player/LiveBuffer.kt)閱讀播放邏輯。[共用資料層](./core/data)處理頻道清單和節目資料。

Aulama 自家程式碼採用 [MITNC-1.0](./LICENSE)。上游 [mytv-android](https://github.com/yaoxieyoulei/mytv-android) 程式碼沿用 [MIT 授權](./licenses/mytv-android-MIT.txt)。感謝 [my-tv](https://github.com/lizongying/my-tv) 和 [fanmingming/live](https://github.com/fanmingming/live)。第三方直播內容的權利屬原權利人所有，請只使用自己擁有或獲授權的來源。
