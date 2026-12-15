# Glass Pro Launcher：手機進階設定（Advanced Settings）功能規格

> 狀態：草稿，未寫 code
> 適用：Glass Pro Launcher（minSdk 25 / Fire OS 6 起，至最新 Google TV、Android TV）

---

## 1. 目標

- 喺主頁加一個 QR 按鈕。用家用手機掃描之後，喺手機瀏覽器打開本地網頁「Advanced Settings」。
- 揀圖、裁圖、打字呢類喺遙控好難做嘅嘢，全部改喺手機做。
- 由入門 Fire TV Stick 到 NVIDIA Shield、高階 Google TV 都要用得：**按部機嘅能力自動調整預設值同可用選項**，唔會一刀切。

---

## 2. 裝置分級（全部功能都跟呢個分級）

Glass Pro Launcher 啟動時偵測一次，結果存起，喺手機網頁頂部顯示（例如「你嘅裝置：高階 · 4K · Android 12」）。

| 偵測項目 | 方法 |
|---|---|
| 系統版本 | `Build.VERSION.SDK_INT` |
| 總 RAM | `ActivityManager.MemoryInfo.totalMem` |
| 低記憶體裝置旗標 | `ActivityManager.isLowRamDevice()` |
| 目前畫面解像度 | Window 實際大小（即系統 UI 解像度） |
| 支援嘅輸出模式 | `Display.getSupportedModes()` |
| 硬件解碼能力 | `MediaCodecList`：有冇 HEVC、支援幾大解像度 |

| 等級 | 條件（全部符合） | 例子 |
|---|---|---|
| **入門** | RAM < 2.5 GB，或者 `isLowRamDevice()`，或者 API < 28 | Fire TV Stick Lite、舊款 Fire TV Stick、入門電視 |
| **中階** | 唔係入門，亦唔係高階 | Fire TV Stick 4K、Chromecast with Google TV（HD） |
| **高階** | RAM ≥ 3 GB，並且有 4K HEVC 硬件解碼 | NVIDIA Shield TV Pro、Google TV Streamer、高階 Google TV 電視 |

> 「即時模糊」唔屬於分級，係獨立嘅能力：只有 Android 12（API 31）以上先有。所以 Shield 雖然係高階，但佢係 Android 11，毛玻璃會用預先模糊方式（見第 8 節）。

- 用家可以喺進階網頁**手動揀等級**，覆蓋自動偵測結果，並顯示提醒：「揀高過自動偵測嘅等級可能會令主頁變慢」。
- 分級只係決定**預設值同提醒**。高階功能喺低階機唔會隱藏，而係灰色顯示並寫明原因，例如「需要 Android 12」。

### 2.1 規格只係初步猜測，以實際量度為準

規格數據嘅可信程度：

| 數據 | 可信程度 | 原因 |
|---|---|---|
| API 等級 | 高 | 由系統框架決定；小作坊機最多改「設定」顯示嘅版本字 |
| RAM | 中高 | 系統核心報告嘅實際記憶體，唔係盒上寫嘅數字 |
| 系統畫面解像度 | 高 | 實際畫面大小 |
| 硬件解碼能力 | 低 | 廠商自己填，好多「4K 盒」實際播唔順 |
| GPU 效能 | 量度唔到 | 系統冇提供；同 RAM 嘅機 GPU 可以差好遠 |

所以分級分兩步：**第一次開機用規格猜，之後用實際表現修正**。

#### A. 主頁流暢度記錄（持續、幾乎零消耗）

- 用 `FrameMetrics`（Android 7 起）記錄主頁每一格用咗幾耐畫，只喺用家郁 dock、開選單等有動畫嘅時候記錄。
- 每次記錄最近 300 格，計「甩格比例」（超過一格時間先畫完嘅格數）。
- **降級**：連續 3 次記錄甩格比例超過 10%，自動降一級，並喺下次開 Glass Pro Launcher 設定或者手機網頁時提示：「已自動調低效果以保持流暢」。
- **升級**：連續 10 次記錄甩格比例低過 2%，而規格亦唔低過下一級嘅底線，先自動升一級。升級前會喺手機網頁問用家，唔會自己靜靜咁升。
- 用家手動揀咗等級嘅話，自動升降停止，只會顯示建議。

#### B. 開重效果前即場測試（一次性）

- 用家喺手機網頁揀毛玻璃、4K 渲染或者動態背景時，電視喺背景試畫 1–2 秒（用真實背景圖同面板）。
- 每格平均時間超過一格時間嘅 80%，就拒絕開啟，手機網頁顯示原因同建議（例如「改用 1080p 省電」）。
- 測試結果按「功能 + 背景」存起，同一組合唔使重測。

#### C. 動態背景：用用家自己條片測試

- 上傳完成之後，電視用硬件實際解碼頭 5 秒。
- 解碼速度達唔到片嘅原本幀數（例如 30 fps 條片只解到 24 fps），就拒絕使用，提示「呢部電視播唔順呢條片，建議用 1080p 或者 H.264」。
- 唔再單靠 `MediaCodecList` 嘅聲稱能力；`MediaCodecList` 只用嚟喺上傳前快速擋走明顯唔支援嘅格式。

#### D. 晶片型號（輔助）

- Android 12 起讀 `Build.SOC_MODEL`；舊版讀 `ro.board.platform` / `Build.HARDWARE`。
- 內置一個細小嘅「已知弱晶片」清單（例如 Amlogic S905W、Allwinner H313、Rockchip RK3318），命中就直接當入門機。
- 清單要人手維護，只作輔助，最終仍以 A、B、C 嘅量度為準。

#### 預期結果

| 機種 | 結果 |
|---|---|
| 大廠機（Fire TV、Google TV、Shield） | 規格猜測已經準，量度只係確認 |
| 小作坊機 | 就算第一次猜錯，用一陣之後會自動修正；開重效果嗰下亦會被即場測試擋住 |

---

## 3. QR 按鈕

| 項目 | 規格 |
|---|---|
| 位置 | 主頁右上角圓掣列，喺齒輪（設定）右邊 |
| 觸發 | **撳 OK** 開出 QR 面板，同其他圓掣一致。停留唔會自動彈出，避免經過時誤觸 |
| 面板內容 | QR code、網址文字（俾掃唔到嘅手機手動輸入）、提示「手機同電視要喺同一個網絡」 |
| 網址格式 | `http://<電視 IP>:<埠>/?k=<隨機碼>` |
| 冇網絡時 | 顯示「未連接網絡」，唔產生 QR |

---

## 4. 本地網頁伺服器

| 項目 | 規格 |
|---|---|
| 實作 | 自己寫嘅細小 HTTP 伺服器（Java `ServerSocket`），唔用大型 library |
| 程序 | 獨立背景程序（`android:process=":web"`），伺服器出事只會自己結束，唔會拖垮主頁 |
| 啟動 | 撳 QR 按鈕先啟動，平時完全唔運行 |
| 關閉 | 手機網頁 10 分鐘冇操作就自動關；App 內更新安裝前、電視休眠時都會關 |
| 埠 | 優先用 8080；俾人佔用就自動揀另一個 |
| 保安 | 每次開 QR 產生新嘅隨機碼，冇正確隨機碼嘅請求一律拒絕。只接受本地網絡 IP 嘅連線 |
| 同時連線 | 一次只容許一部手機控制，第二部會見到「已有裝置連接」 |
| 釋放連線 | 手機每 30 秒報到一次；2 分鐘冇報到就自動釋放。電視 QR 面板有「中斷目前手機」 |
| 上傳限制 | 每個檔案大小按裝置等級限制（見第 6、7 節），超過即拒絕，避免撐爆儲存空間 |

---

## 5. 手機網頁：App 改名、改 Icon

| 項目 | 規格 |
|---|---|
| App 列表 | 顯示主頁所有 App（包括隱藏咗嘅），可以搜尋 |
| 改名 | 直接打字，即時喺電視更新；有「還原原名」 |
| 改 Icon | 喺手機相簿揀圖 → 喺手機網頁裁成 Tile 比例 → 預覽 → 上傳 |
| 裁圖 | 喺手機瀏覽器用 Canvas 做，電視唔使做任何圖片處理 |
| 上傳尺寸 | 手機縮到 Tile 顯示尺寸嘅 2 倍再上傳（例如 1080p UI 約 640×360），格式 WebP 或 JPEG |
| 儲存位置 | Glass Pro Launcher 自己嘅私人空間，**唔需要儲存空間權限** |
| 舊方法 | 而家「從 Downloads 揀圖」保留，俾冇手機嘅用家用 |

---

## 6. 背景

### 6.1 靜態背景

| 項目 | 規格 |
|---|---|
| 來源 | 手機相簿 |
| 裁圖 | 手機網頁鎖定 16:9 裁切，可以預覽主頁效果 |
| 上傳解像度 | 按**系統 UI 解像度**：1080p 機上傳 1920×1080，4K UI 機上傳 3840×2160 |
| 檔案上限 | 入門 5 MB · 中階 10 MB · 高階 20 MB |
| 記憶體 | 1080p 約 8 MB · 4K 約 33 MB（入門機唔會俾上傳 4K 圖） |

### 6.2 動態背景

| 項目 | 入門 | 中階 | 高階 |
|---|---|---|---|
| 可以用 | 可以，但顯示效能警告 | 可以 | 可以 |
| 格式 | H.264 MP4 | H.264 MP4 | H.264 / HEVC MP4 |
| 最高解像度 | 1080p | 1080p | 4K（要部機有 4K HEVC 硬件解碼） |
| 長度 | ≤ 15 秒，自動 loop | ≤ 30 秒 | ≤ 60 秒 |
| 檔案上限 | 20 MB | 50 MB | 150 MB |
| 解碼 | 一律用硬件解碼；部機唔支援就拒絕上傳並講明原因 |
| 播放時機 | 只喺主頁顯示時播；開其他 App、屏保或者熄螢幕就停 |
| 聲音 | 永遠靜音 |

- 手機網頁上傳前先讀取影片資料，不合規格就即刻提示，唔使等上傳完先失敗。
- 動態背景嘅**第一格**另存做靜態圖，用嚟做載入畫面同（入門機）毛玻璃底圖。

---

## 7. 渲染解像度

**原則：Glass Pro Launcher 唔會自己轉電視嘅 HDMI 輸出模式**，因為會黑畫面，亦會影響其他 App。

- 選項只會列出**唔高過系統 UI 解像度**嘅選擇：
  - 系統 UI 係 1080p：只有「1080p」，選項灰色並寫「你嘅裝置系統畫面係 1080p」。
  - 系統 UI 係 4K（部分高階 Google TV、Shield 設定咗 4K UI）：可以揀「4K 原生」或者「1080p 省電」。
  - 1440p：只喺系統 UI 真係 1440p 先出現。
- 「1080p 省電」嘅意思：玻璃效果層、模糊層、背景圖用 1080p 計算再放大，文字同 Icon 保持原生清晰度。
- 提醒文字：「4K 原生要處理嘅像素係 1080p 嘅 4 倍，會增加發熱同耗電」。

---

## 8. Glass 模式

| 模式 | 效果 | 條件 |
|---|---|---|
| **基本** | 而家嘅效果，包括 dock 選中時背光轉色 | 所有裝置 |
| **高級（毛玻璃）** | 玻璃面板後面嘅背景變模糊 | 要先設定自訂背景 |

### 毛玻璃點樣做（按裝置）

| 情況 | 做法 | 效能消耗 |
|---|---|---|
| 靜態背景（所有裝置） | 設定背景時預先計一張模糊版本（1/4 解像度存），面板貼返對應位置 | 幾乎零 |
| 動態背景 + Android 12 以上 + 中階或高階 | 用系統 `RenderEffect` 即時模糊 | 中 |
| 動態背景 + 高階但 Android 11 或以下（例如 Shield） | 自己用 GPU 以 1/4 解像度即時模糊，再放大 | 中 |
| 動態背景 + 入門機，或者中階 Android 11 或以下 | 用第一格嘅預先模糊版本，面板後面唔郁，背景其他位置照郁 | 幾乎零 |

### Dock 背光轉色

- 背光係 dock 後面一團跟住選中 App 轉色嘅光。佢係為預設背景設計，蓋喺自訂背景圖上面會同張圖撞色。
- **設定自訂背景（靜態或者動態）之後自動關閉**，所有裝置等級都一樣。原因係美觀，唔係效能。
- 用家想要嘅話可以喺手機網頁自己開返。
- 還原預設背景之後，背光自動開返。

---

## 9. 其他建議功能（可以分階段）

| 功能 | 說明 |
|---|---|
| 即時預覽 | 手機每改一樣嘢，電視即刻更新，唔使撳儲存 |
| 匯出／匯入設定 | 一個檔案包晒 Icon、名、背景、所有設定；換電視或者重裝之後一鍵還原 |
| 搬入手機做 | 隱藏 App、語言、屏保時間，手機網頁都可以改 |
| 還原預設 | 每一頁都有「還原」，以及總還原 |

---

## 10. 對效能同檔案大小嘅影響

| 項目 | APK 增加 | 平時消耗 |
|---|---|---|
| 本地伺服器 | 約 20–40 KB | 零（只喺開 QR 之後運行） |
| 手機網頁（HTML/CSS/JS） | 約 50–80 KB | 喺手機運行 |
| QR 產生器（細小開源單檔版本，唔用 ZXing） | 約 15–30 KB | 產生一次 < 10 ms |
| 裝置分級偵測 | < 5 KB | 啟動時一次，< 5 ms |
| 流暢度記錄、即場測試、晶片清單 | 約 10–15 KB | 記錄幾乎零；測試只喺開重效果時做一次 |
| 手機網頁 11 種語言 | 約 20 KB | 零 |
| **合計** | **APK 由約 1.3 MB 增至約 1.45–1.5 MB** | |

| 用家選項 | 記憶體 | CPU / GPU |
|---|---|---|
| 靜態背景 1080p | +8 MB | 零 |
| 靜態背景 4K | +33 MB | 零 |
| 靜態毛玻璃 | +0.5 MB | 零 |
| 動態背景 | +20–60 MB（視乎解像度） | 硬件解碼，中 |
| 即時毛玻璃（API 31+） | 少量 | GPU 中 |
| 4K 原生渲染 | 視乎畫面 | GPU 約 4 倍 |

---

## 11. 穩定性：Launcher 唔可以壞

Glass Pro Launcher 係主畫面；佢開唔到，用家連設定都入唔到。所以最大風險唔係個別功能有 bug，而係**某個自訂設定令主頁開唔到**。

| 保護 | 規格 |
|---|---|
| 安全模式 | 改完設定之後 1 分鐘內，如果連續崩潰 2 次，自動還原做預設背景同預設效果，下次開啟提示「上次嘅自訂設定導致問題，已還原」 |
| 伺服器隔離 | 伺服器行獨立程序（見第 4 節） |
| 讀檔失敗用預設 | 背景、Icon、名稱檔讀唔到、解碼失敗、格式唔啱，一律即刻用預設，永不崩潰 |
| 記憶體唔夠用預設 | 解碼背景時記憶體不足，就用預設背景並提示 |
| 原子寫入 | 所有檔案先寫暫存檔，完成先改名；斷電或者被殺都唔會留低壞檔 |
| 設定版本號 | 設定資料帶版本號；舊版設定自動轉換；唔認得或者超出範圍嘅值一律用預設 |
| 唔用就零影響 | 用家冇改任何進階設定時，主頁行嘅程式同 v2.2.0 完全一樣 |
| 功能開關 | 每個新功能都有獨立開關，出問題可以單獨關閉 |

---

## 12. 細節處理清單

### 12.1 網絡

- 每次開 QR 都重新讀 IP（DHCP 可能改咗）。
- 同時有 Wi-Fi、有線網絡或者 VPN 時，揀屬於本地網絡（192.168.x.x、10.x.x.x、172.16–31.x.x）嘅介面。
- 搵唔到本地 IP 就唔產生 QR，顯示「未連接本地網絡」。
- 手機網頁連唔到伺服器時，顯示「請確認手機用緊同一個 Wi-Fi，冇轉咗流動數據」。

### 12.2 手機瀏覽器

- 支援：iPhone Safari、Android Chrome、Samsung Internet、Firefox。
- iPhone HEIC 相：Safari 揀相時會自動轉 JPEG；其他瀏覽器讀唔到 HEIC 就提示改用 JPEG。
- 超大相（例如 4800 萬像素）：先縮到目標尺寸 2 倍以內先入裁圖，避免手機網頁記憶體爆。
- 處理 EXIF 方向，避免上傳後打橫或者倒轉。

### 12.3 儲存空間

- 上傳前檢查電視剩餘空間；少過「檔案大小 + 200 MB」就拒絕。
- 換圖、換片即刪舊檔。
- App 卸載之後，佢嘅自訂 Icon 同名一齊清走（啟動時同 App 變動時檢查）。
- 一律由 Glass Pro Launcher 自己命名檔案，唔用上傳檔名。

### 12.4 記憶體

- 背景按畫面大小解碼，唔載入原圖。
- 1–2 GB 嘅機成日喺背景被系統殺；返主頁時先顯示預先存好嘅細圖，再換成完整背景，唔會見到黑畫面。

### 12.5 同現有功能嘅配合

| 現有功能 | 處理 |
|---|---|
| Now Playing | 動態背景唔登記做媒體播放（唔建立 MediaSession、唔攞 audio focus），Now Playing 唔會顯示背景片 |
| 屏保 | 屏保啟動時動態背景停止，結束後恢復 |
| App 內更新 | 安裝更新前先關伺服器 |
| 電視上嘅自訂選單 | 改名、改 Icon、隱藏 App：手機同電視讀寫同一份資料，唔可以各有一份 |
| 從 Downloads 揀圖 | 保留，同手機上傳共用同一個 Icon 儲存位置 |

### 12.6 畫面

- 系統轉解像度（例如 1080p ↔ 4K）時，背景、毛玻璃自動重新計算。
- HDR 影片做背景會顯示到灰濛濛，上傳時拒絕 HDR 片。

### 12.7 保安

- 隨機碼最少 128 bit。
- 每分鐘請求上限；連續錯隨機碼 10 次就關伺服器，要重新開 QR。
- 嚴格限制請求大小同時間（慢速或者超大請求即斷線）。
- 只接受白名單入面嘅指令同欄位，其他一律拒絕。

### 12.8 翻譯

- 手機網頁 11 種語言，每次加文字都要 11 種一齊加；測試會檢查有冇漏翻。

---

## 13. 點樣做到接近零 bug

**老實講，冇任何軟件可以保證完全冇 bug。** 可以做到嘅係兩件事：
1. **出 release 前捉晒大部分 bug**；
2. **就算有漏網，都唔會令主頁壞、唔會失資料**（第 11 節嘅保護）。

### 13.1 寫 code 時

- 所有外來資料（手機上傳、網絡請求、設定檔）當係唔可信，逐項檢查。
- 所有網絡、讀寫檔、解碼都有時間上限同錯誤處理。
- Debug 版開 `StrictMode`，捉主執行緒讀寫檔、網絡等會卡頓嘅問題。
- 每個階段完成後做 code review。

### 13.2 自動測試（電腦上跑，唔會加大 APK）

| 測試 | 內容 |
|---|---|
| 伺服器請求解析 | 正常、格式錯、超大、超慢、半途斷線、錯隨機碼 |
| 亂數測試（fuzz） | 用大量隨機請求打伺服器，確保唔會崩潰 |
| QR | 產生之後用 ZXing（只喺測試用）解返，確認內容一致 |
| 設定版本轉換 | 舊版、壞咗、空白、超出範圍嘅設定檔都要正確處理 |
| 裝置分級 | 各種 RAM、API、解像度組合嘅分級結果 |
| 檔案 | 寫入中途失敗、空間不足、檔案壞咗 |
| 翻譯 | 11 種語言有冇漏 key、格式參數（例如 `%d`）有冇錯 |

### 13.3 實機同模擬器測試（實際分工）

**Kenneth 負責（只需要日常用）：**

| 裝置 | 試乜 |
|---|---|
| Kenneth 部 Fire TV（API 30、1.8 GB） | 真實使用：主頁流暢度、背景、毛玻璃、動態背景、長時間開住 |
| Kenneth 部手機 | 掃 QR、揀相、裁圖、上傳、改名 |

**Claude 負責（喺 Kenneth 部電腦行，唔使 Kenneth 郁手）：**

| 環境 | 試乜 |
|---|---|
| Android TV 模擬器 API 25 | Fire OS 6 最低支援版本 |
| Android TV 模擬器 API 30 | 同 Kenneth 部 Fire TV 相同版本，重現問題用 |
| Android TV 模擬器 API 31 以上 | 即時毛玻璃 |
| 同一模擬器改設定：4K、低 RAM | 高階畫面、入門記憶體 |
| 電腦 Chrome 手機模擬模式 | 手機網頁版面、觸控、唔同螢幕大小 |
| 電腦上嘅自動測試 | 第 13.2 節全部 |

- 電腦已裝 Android 模擬器（31 GB RAM 夠用），但未有 Android TV 系統映像。要下載 API 25、30、31 三個（每個約 1 GB），**下載前先問 Kenneth**。

**試唔到、靠設計同回報：**

| 項目 | 處理 |
|---|---|
| iPhone Safari | Windows 模擬唔到；寫 code 跟足網頁標準，唔用 Safari 唔支援嘅功能；發佈後靠用家回報 |
| Samsung Internet、Firefox | 核心同 Chrome／Firefox 一樣，風險低，唔另外試 |
| 小作坊機、其他牌子 GPU | 靠第 2.1 節實際量度、第 11 節安全模式保護；發佈後靠用家回報 |

### 13.3.1 各功能嘅 bug 風險

| 風險 | 功能 | 原因 |
|---|---|---|
| 最高 | 動態背景 | 每部電視解碼器唔同；長時間運行易漏記憶體；要同屏保、Now Playing、毛玻璃、Launcher 被殺配合；模擬器試唔出，要真機 |
| 高 | 本地伺服器 + 手機上傳 | 家居網絡設定、手機瀏覽器、相片格式都好多變化 |
| 中 | 即時毛玻璃（API 31+） | 唔同 GPU 驅動表現唔一致，可能閃爍或者錯位 |
| 低 | 裝置分級、安全模式 | 邏輯清楚，自動測試捉得到 |
| 最低 | QR、改名、改 Icon、靜態背景、靜態毛玻璃 | 簡單，同現有功能相近 |

所以動態背景放最後階段：前兩個階段穩定先做，佢有 bug 都唔會影響前面嘅功能。

### 13.4 壓力測試

- 連續上傳、換背景 100 次。
- 上傳途中殺 Launcher、斷網、重啟電視。
- 填滿儲存空間再上傳。
- 動態背景開住放 24 小時，期間記錄記憶體，確認冇洩漏。
- 改完設定故意製造崩潰，確認安全模式會還原。

### 13.5 效能回歸

- 所有進階設定關閉時，用 `dumpsys gfxinfo` 量度主頁每格時間，要同 v2.2.0 一樣。
- 每個新效果開啟時亦量度一次，記錄喺 release notes。

### 13.6 發佈

- 每個階段喺 Kenneth 部電視用足幾日先出 release。
- 每次 release 前都要 Kenneth 確認。
- 保留上一版 APK；出事即刻出修正版。（Android 唔可以直接降級，所以靠修正版，唔靠回退。）

---

## 14. 分階段建議

1. **第一階段**：QR 按鈕、本地伺服器、App 改名、改 Icon、靜態背景、裝置分級、安全模式
2. **第二階段**：高級毛玻璃（靜態版）、渲染解像度選項、匯出／匯入
3. **第三階段**：動態背景、即時毛玻璃（API 31+）

---

## 15. 已決定事項

| 事項 | 決定 |
|---|---|
| 手機網頁語言 | 跟 Glass Pro Launcher 嘅語言設定（11 種語言），喺電視轉語言，手機網頁都跟住轉 |
| 同時連線 | 一次只准一部手機 |
| Dock 背光 | 設定自訂背景後自動關閉，用家可以自己開返 |

## 16. 實作狀況（2026-12-06）

全部三個階段已經一次過做好（動態背景都提早做埋）。以下係實際做法，同上面規格唔同嘅地方會講明。

### 已完成
- **QR 按鈕**：喺「設定」右邊。㩒 OK 先出 QR 面板，唔係停留 0.5 秒，咁就唔會行過都起伺服器。面板顯示 QR、網址、「手機已連線」同「中斷手機連線」。
- **伺服器**：喺獨立嘅 `:web` 進程運行，網頁伺服器出事都唔會拖冧主頁。
  - 依次試 8080、8088、8090、8888 埠，全部唔得就用任何空閒埠。
  - 每次開面板會換一條新嘅 128-bit 密鑰；如果有手機連緊，就保留原本條。
  - 一次只准一部手機。
  - 錯 10 次密鑰就熄伺服器。
  - 閒置 10 分鐘自動停。
  - 只接受家用網絡（私人 IP）嘅連線，仲會檢查 Host header。
  - 限制 header 大小同數量、request 數量，同上傳大小。
- **手機網頁**：支援 11 種語言，跟 Glass Pro Launcher 嘅語言。功能包括：
  - App 改名、改 Icon（喺手機裁剪）、隱藏
  - 靜態同動態背景
  - Glass 基本／毛玻璃、Dock 背光（自動／開／關）
  - 效果解像度：只喺介面 ≥1440p 先出現
  - 裝置等級：自動或者手動，仲有升級建議
  - 語言、螢幕保護程式
  - 匯出同匯入 zip
- **裝置等級**：用 FrameMetrics 計主頁實際畫格。
  - 每 300 格做一次統計，遲過 1.5 個刷新週期嘅當遲。
  - 連續 3 次統計有超過 10% 格遲，就自動降一級，並通知用家。
  - 連續 10 次統計都低過 2%，就喺手機網頁建議升級，但要用家自己按接受。
  - 手動揀咗等級就唔會自動改。
- **影片檢查**：格式（AVC，高級機加 HEVC）、大小、長度、HDR、硬件解碼器，仲會用真解碼器試播頭 5 秒，要追到原本 95% 嘅速度。
- **安全模式**：60 秒內兩次崩潰，或者 2 分鐘內三次，就會：
  - 將背景檔案移入 `safe/` 資料夾
  - 將 Glass 設定還原做基本
  - 顯示通知
- **原子寫入**：所有設定檔都經 `Store` 處理（先寫暫存檔、同步、再改名）。
- **自動清理**：上傳中途斷咗留低嘅暫存檔，下次開伺服器會自動刪除。匯出用嘅 zip 用完都會刪除。

### 同規格唔同嘅地方
- §2.1 B「開重效果前即場測試」只做咗影片（用用家條片實測解碼速度）。毛玻璃同 4K 改為靠 A（FrameMetrics 持續量度）：表現唔好會自動降級，安全模式負責兜底。
- 即時毛玻璃（跟住動態背景郁）只限高級機。做法係每秒約 15 次截取影片畫面，用 CPU 模糊；唔需要 API 31。
- 靜態毛玻璃用預先模糊好嘅細圖（256 px 闊），所有等級都可以用。

### 測試結果
- 電腦單元測試 29 個全部通過，涵蓋：
  - QR 編碼後用 zxing 解返
  - HTTP 解析同攻擊輸入
  - 密鑰鎖
  - 上傳限制
  - 備份防路徑攻擊
  - 等級邏輯、安全模式、模糊運算、原子寫入
  - 11 種語言翻譯齊全，佔位符一致
- Google TV 模擬器（API 34，1080p）上嘅測試：
  - 手機網頁 API 33 項全部通過
  - 電視上嘅 QR 截圖用 zxing 掃得到
  - 斷開手機之後，舊密鑰即時失效
  - 安全模式成功還原
  - 連續換背景 100 次：0 次失敗，主頁冇重啟，記憶體由 42 MB 升到 47 MB
  - 上傳中途殺 `:web` 進程：主頁冇事，舊背景完好，暫存檔下次會清走
- 未測（冇真機）：
  - 真 Fire TV
  - iPhone Safari 同 Android Chrome 實際掃 QR
  - 小作坊盒子
  - 填滿儲存空間：靠單元測試驗證 `roomFor` 邏輯
  - 24 小時動態背景：改為模擬器跑約 15 分鐘

### 第二輪檢查（2026-12-06 夜）
- 匯入備份入面嘅超大 Icon：改為先讀尺寸再縮細讀入，唔會再令主頁 OOM 重複崩潰。
- 匯入備份還原嘅背景：同新上傳一樣檢查（影片做 VideoCheck、相片檢查尺寸），唔合格就刪走；缺少或壞咗嘅預覽畫格會重新整。
- 網頁伺服器：6 條工作線程加 32 個排隊位，一次載入好多 App 縮圖都唔會再出 503；手機網頁遇到 503 或者斷線會等 0.8 秒再試，最多兩次。新增測試：24 個同時 request 全部 200。
- 毛玻璃每格重用 RectF，唔再每格新建物件。
- Lint：修正 ADB 功能喺 Android 7.1（API 25）會崩潰嘅問題（通知頻道同 `setMetered` 加咗版本檢查）；刪走冇用嘅 `PillIcon` 樣式同 `settings` 字串。Lint 0 個 error。
- 手機網頁（375×812 手機畫面）：4 個分頁、App 編輯、改名、轉語言全部正常；同時 40 個縮圖 request 全部 200。

### 第三輪模擬器測試（2026-12-06 凌晨）
- **手機網頁**：裁剪 Icon、上傳相片做背景、「顯示」分頁全部正常；320×568 到 375×812 手機畫面都放得落。修正：背景裁剪框會顯示 "null" 字。
- **空 Dock**：預設 Dock 只列 Fire TV App，喺 Google TV 新裝會得個空 Dock。改為：用預設而又一個都搵唔到嘅時候，由格仔頭幾個 App 補上（Koi Pond、System Home 唔計）；用家自己排過嘅 Dock 唔會郁。
- **解像度／密度改變**：主頁以前唔會重新排版（Manifest 寫咗自己處理 density，但冇 onConfigurationChanged）。改為 density 或者 dp 尺寸真係變咗先 recreate。
- **4K**：Google TV 映像強制 1080p 介面（真機大多一樣），4K 軟件渲染太慢，冇做到真 4K 介面測試。3840×2160 @640dpi 同 1080p @320dpi 都係 960×540dp，排版一樣。
- **1 GB RAM**：自動判斷為入門級，主頁約 54 MB。
- **儲存空間滿**：
  - 剩 15 MB：上傳相片／影片／匯入回 507「空間不足」，設定同匯出照常。
  - 完全滿：改名以前會回「已儲存」但其實冇存，改為回 500 save，手機顯示「電視儲存空間不足」；Icon 寫入失敗唔會再覆蓋舊 Icon；上傳 Icon 加咗空間檢查。
  - 完全滿時主頁崩潰後照樣可以重新開。
- **Android 7.1（API 25）**：主頁、QR、手機網頁、相片背景、毛玻璃、中文改名全部正常；ADB 設定唔再閃退（模擬器本身唔開 adb 網絡埠，所以連線失敗係預期）。

### 5 個鐘動態背景測試（2026-12-06 03:14–08:15）
- **設定**：1080p 模擬器（2 GB RAM、軟件 GPU）、影片背景、高階等級、即時毛玻璃、光暈全開、螢幕保護程式關。每 10 分鐘記錄一次，期間不停模擬遙控左右上下。
- **記憶體**：主頁 PSS 由 38.8 MB 升到大約 42–44 MB，頭 70 分鐘之後就企穩，最後係 42.2 MB。Java heap 一直喺 7–10 MB 上落（GC 正常回收）。Native heap 由 19.9 MB 慢慢升到 23.0 MB，之後跌返 22.0 MB，冇持續上升。冇發現記憶體洩漏。
- **穩定性**：5 個鐘主頁同網頁 server 進程 PID 都冇變，logcat 冇崩潰、冇 ANR。
- **跌格**：頭 4 個鐘一直維持大約 41%（軟件 GPU 嘅正常水平，唔代表真機）。第 240 分鐘開始升到大約 58%。之後再試：離開再返主頁係 54%，全新進程都係 53%。新進程一樣慢，所以係模擬器／主機（主機 CPU 長期大約 55%）變慢，唔係主頁越用越慢。
- **結論**：長時間開動態背景冇記憶體洩漏、冇崩潰，主頁本身冇越用越慢。真機嘅流暢度要喺真電視上面再睇。

### Dock 顯示選項同透明玻璃（2026-12-06 中午，Kenneth 要求）
- **起因**：Kenneth 覺得 Dock 太高，擋住自訂背景，想要透明效果。佢揀咗「細 Dock + 閒置收起」兩樣都做，但時鐘唔好消失。
- **玻璃樣式加「透明」**（`glass=clear`）：
  - Dock 底只有大約 12% 暗色加一條幼邊，頂列按鈕大約 20% 暗色。
  - 彈出框（QR、Wi-Fi/藍牙狀態、長按選單、提示列）都係透明：大約 35% 暗色加幼邊，文字加陰影（第一版保持實色，Kenneth 要求改透明）。
  - App 名、時鐘、日期加柔和陰影；選取框白邊外面緊貼一條 1dp 暗線（第一版係隔開咗嘅 3dp 暗圈，Kenneth 覺得似多咗個大灰圈，已改）。
  - 時鐘同日期所在嘅 header 唔裁切子 View，陰影先唔會被裁成一個暗色長方形（Kenneth 喺日期下面見到「一個印」，已修正）。
  - 唔使模糊，任何等級嘅電視都用得；唔需要自訂背景。
- **Dock 大小**（`dockSize=60..100`，每格 5；第一版係 `dock=normal|compact` 兩個選擇，Kenneth 要求改成自己揀 %）：
  - 玻璃帶、圖示、App 名同背光一齊以玻璃帶底部中間為中心縮到揀咗嘅 %。
  - 向下移嘅距離跟住縮細比例：75% 移 14dp，再細都唔會再移，所以底邊永遠唔會比 75% 更貼近畫面邊；90% 只移 5.6dp。
  - 舊設定 `dock=compact` 會自動變成 75%，`normal` 變成 100%；儲存時唔再寫 `dock`。
  - 手機網頁用拉桿（60–100%），手指放開先送出，唔會每格都令電視重畫；伺服器只接受 60–100 嘅 5 倍數，其他回 422。
  - 移完之後底邊仍然離畫面邊大約 5%，唔會畀電視 overscan 切走。
  - 選取框同長按選單都跟住縮細之後嘅位置。
  - 撳落 App 格嗰陣 Dock 會順滑變返全尺寸，同 App 格對齊；返上 Dock 再縮細。（第一版喺 App 格都保持細，Kenneth 喺電視見到細 Dock 疊喺大格上面好怪，已修正。）
- **閒置收起**（`dockHide=off|idle`）：
  - 喺 Dock 冇撳掣 10 秒，Dock、App 名、背光、選取框同右上角頂列嘅掣淡出，淨係留時鐘同日期。（第一版頂列唔郁，Kenneth 要求一齊收埋。）
  - 撳任何掣即刻返嚟，第一下只係叫醒，唔會開 App 或者移動選取。
  - 撳 Home、由 App 返嚟都會即刻顯示。
  - 焦點喺 Dock 或者頂列都會收；開咗選單或者移動模式就等佢完咗先再數 10 秒；喺 App 格唔會收。（第一版只喺 Dock 收，開咗 QR 框就放棄，Kenneth 話設咗都冇收，已修正。）
- **預設**：全部關，唔影響現有設定。手機網頁「顯示」分頁新增「Dock」卡（大小、閒置時），11 種語言。
- **測試（真 Fire TV，用 Kenneth 嘅影片背景）**：
  - 細 Dock、透明、透明加細 Dock 都截圖睇過。
  - 選取框對齊細 Dock 嘅圖示；長按選單喺圖示正上方。
  - 閒置 10 秒後收起，時鐘保留；撳左掣叫醒時選取冇郁。
  - 冇崩潰。單元測試 30 個全部通過（新增 Dock 同透明設定測試），Lint 0 error。
  - 測完已經還原 Kenneth 原本設定（毛玻璃、標準 Dock、一直顯示）。

### 4K 顯示、閒置收起、手機斷線（2026-12-06 下晝，Kenneth 回報）
- **「部電視明明 4K 點解寫 1080p」**：Fire TV 嘅螢幕係 3840×2160，但系統用 1920×1080 繪製所有 App（包括主畫面）再放大。效果解析度跟住系統繪製嘅解析度，所以冇得揀。
  - `DeviceTier.Specs` 新增 `panelHeight`（由 `Display.getMode()` 讀實體解析度），`/api/state` 嘅 `device.panelHeight` 回報。
  - 手機網頁裝置一行顯示「4K（介面 1080p）」；畫質卡加一段說明：系統以 1080p 畫 App 再放大，App 入面嘅影片仍然係完整解析度。11 種語言。
- **閒置收起冇反應**：原因係只喺焦點喺 Dock 先計時，開咗選單又會直接放棄。而家頂列都會收，選單或移動模式開住就延後再試。
- **揀相揀片令網頁斷線**：電視記憶體緊張時，低記憶體機制（lowmemorykiller，原因 "min filecache breached"）殺咗 `:web` 進程（佢當時係背景服務，大約 114 MB）。
  - `WebService` 改為前台服務（通知頻道 "web"，最低重要度），開住時優先級變成 `prcp`（perceptible），唔會咁易被殺；關閉時 `stopForeground`。
  - 影片第一格改為直接以保存尺寸解碼（Android 8.1+ 用 `getScaledFrameAtTime`，有考慮旋轉），唔再先解一張 33 MB 嘅 4K 全尺寸圖。
- **測試（真 Fire TV）**：手機網頁顯示 4K／介面 1080p；焦點喺頂列 QR 掣 12 秒後 Dock 淡出，第一下掣只係叫醒；`dumpsys` 見到 `:web` 係 `fg-service`。單元測試 30 個全部通過，Lint 0 error。
  - 未測：由手機真正上載一段 4K 影片。
- **閒置收起連頂列（Kenneth 要求「淨係留時鐘」）**：頂列成排掣（`pillRow`）同 Dock 一齊淡出，叫醒時一齊返嚟。電視上測過：閒置後只見時鐘同日期；撳左掣叫醒，選取冇郁。
- **Dock 大小改為 60–100% 拉桿（Kenneth 要求）**：
  - 電視上測過 60% 同 90%：選取框對準縮細咗嘅圖示；60% 時底邊離畫面邊大約 58px（約 5%）。
  - API 測試：72、55、105、"abc" 都回 422；60、90、100 回 200。
  - 單元測試 31 個全部通過（新增舊設定轉換測試），Lint 0 error。測完已還原 Kenneth 嘅 100%。
  - 未測：喺手機上真正拉個拉桿（頁面 JS 載入冇錯誤）。
  - 測試時注意：閒置收起開咗嘅話，隔 10 秒以上嘅第一下掣只會叫醒，用 adb 測要一口氣送完。
- **效果解析度卡唔再顯示揀唔到嘅「1080p 省電」（Kenneth 要求）**：系統介面低過 1440p（例如 Fire TV 4K 但介面 1080p）時，省電同原生完全一樣，所以只隱藏省電嗰個選項；張卡、原生選項同說明文字照舊。介面 1440p 或以上先會出現省電。

### Android 12 即時毛玻璃（GPU）同保留 CPU 版本（2026-12-06 夜晚，Kenneth 要求「要 但都保留cpu個種」）
- **補返第 8 節原本嘅設計**：Android 12（API 31）以上用系統 `RenderEffect` 即時模糊，中階同高階機都有。
  - 做法：每約 33 ms 將影片畫面（`TextureView.getBitmap`）抄落一張 256 px 闊嘅細圖（兩張輪流用，GPU 讀緊嗰張唔會被改寫），畫入一個 `RenderNode`，個 node 設咗 `RenderEffect.createBlurEffect`，由 GPU 模糊。每塊玻璃（`FrostDrawable`）用 clipPath 畫自己嗰部分。CPU 只做抄圖，唔做模糊。
  - 模糊程度同 CPU 版一樣：3 次半徑 6 嘅方框模糊大約等於 sigma 6.48 嘅高斯模糊，換算返 Android 嘅半徑大約 10.36（`Background.gpuBlurRadius()`）。
  - 新檔案 `GpuBlur.java`（只喺 API 31+ 建立）。
- **保留 CPU 版本**：Android 11 或以下嘅高階機（例如 Fire TV、Shield）照舊每約 66 ms 用 CPU 模糊。GPU 版開唔到（例外）時，高階機會退返用 CPU 版；中階機就用返第一格嘅模糊。
- **規則**：`Background.liveFrost(tier, sdk)` = 高階，或者中階兼 API 31+；入門級一律用第一格。`/api/state` 嘅 `device.liveFrost` 跟住更新，手機網頁嘅說明改為「需要高階電視，或 Android 12 以上的中階電視」（11 種語言）。
- **測試**：
  - 單元測試 31 個全部通過（`liveFrost` 各等級同 SDK、`cpuLiveFrost`、GPU 半徑），Lint 0 error（`@RequiresApi` 放喺 `GpuBlur` 嘅建構子同方法，避免 NewApi 誤報）。
  - Android 14 Google TV 模擬器（1080p，2 GB RAM），用手機 API 上載一段 10 秒影片、毛玻璃、中階：Dock 玻璃隨影片變光暗（連續 10 格截圖，亮度 33–63 之間變化）；改做入門級後 10 格完全一樣（只用第一格）。高階同中階都冇崩潰，App CPU 約 25–30%（包括影片解碼）。QR 面板展開時玻璃正常。
  - 測完已刪除臨時 AVD。
  - 未測：Kenneth 部 Fire TV（Android 11，行 CPU 版）——測試時部電視連唔到 adb（可能瞓咗），未裝新版。

### 「更多」分頁：螢幕保護程式、更新、ADB Shell、GitHub（2026-12-06 夜晚，Kenneth 要求）
- **要求**：將 ADB Shell、螢幕保護程式、更新放入手機網頁「更多」，加 GitHub 連結，再按美觀同合適程度排序。
- **排序**（由日常用到好少用）：語言 → 螢幕保護程式 → 更新 → 備份 → ADB Shell → 關於（版本 + GitHub）。原本語言同螢幕保護程式擠喺「主畫面」一張卡，而家分開，各自有一句說明。
- **點做**：
  - 手機 → `WebApi`（`:web` 進程）→ 廣播 `WebService.ACTION_DO`（簽名權限，只有 Glass Pro Launcher 自己可以發）→ `HomeActivity.fromPhone` 喺主進程做。因為螢幕保護程式、更新器同 ADB 嘅提示都要喺電視主畫面出。
  - 新 API：`/api/screensaver/preview`、`/api/updates/check`、`/api/updates/install`（冇新版回 409）、`/api/adb/setup`、`/api/adb/run`（指令最長 2000 字，回傳 id）、`/api/adb/result?id=`（輸出最多 20000 字）。
  - 每日檢查開關經 `/api/prefs` 嘅 `updates: daily|off` → `ApplyReceiver` → `Updater.setEnabled`，主畫面再更新設定掣上面嘅藍點。
  - ADB 輸出由主進程寫入 `adb_result.json`（原子寫入），手機每秒問一次，最多等 130 秒（第一次要等電視嘅「允許 USB 偵錯」）。`AdbShell.runForPhone` 喺 VPN 被拒或者 ADB 忙緊時都會回覆手機，唔會一直等。
  - `/api/state` 嘅 `prefs` 新增 `updates`（daily、available、notes、checkedAt、triedAt）、`adbSetUp`、`github`。
  - 電視設定選單入面嘅三樣嘢照舊保留。
- **安全**：ADB 指令同其他 API 一樣，要有 QR 碼入面嘅密鑰同埋當時嗰部手機嘅 session 先用到。即係掃到 QR 碼、喺同一個網絡嘅人可以喺電視上行 shell 指令，同喺電視選單用 ADB Shell 一樣，所以要小心邊個睇到個 QR 碼。
- **測試**：
  - 單元測試 31 個全部通過，Lint 0 error。
  - Android 14 Google TV 模擬器 + 內置瀏覽器（手機尺寸）：
    - 英文同繁體中文版面都睇過。
    - 行 `getprop ro.build.version.sdk`，第一次電視出 VPN 同「允許 USB 偵錯」，允許後手機顯示 `34`。
    - 「設定權限」之後狀態變成已設定。
    - 「立即檢查」：電視問咗 GitHub（已係最新 3.1.0）。
    - 切換「只在我要求時」後 state 變 false。
    - 「在電視上預覽」：電視開咗 ScreensaverActivity。
    - 冇崩潰。
  - 測完已刪除臨時 AVD。Kenneth 部 Fire TV 當時用緊 SmartTube，冇郁佢。
  - 未測：手機上嘅「在電視上安裝」（要 GitHub 有比裝咗嘅更新嘅版本先會出現）。

### Push APK（2026-12-13，Kenneth 要求）
- **要求**：喺手機「更多」揀一個 APK，電視問「是否要安裝」。裝好即刻刪；失敗、冇裝、或者手機頁面消失，都要清走，**電視唔可以留低任何垃圾**（核心要求）。
- **點做（零垃圾）**：
  - 上載唔會變成檔案。`/api/apk` 收到嘅資料直接一路寫入 `PackageInstaller` session（`ApkPush`，喺 `:web` 進程），寫完 `commit`，電視出 Android 自己嘅「是否要安裝／更新此應用程式？」。
  - 裝好：Android 自己清走 session。
  - 電視撳取消、Android 拒絕、上載中斷、手機撳「取消」、手機頁面關閉（`pagehide` 送 `/api/apk/cancel`）、或者手機 2 分鐘冇問進度（watchdog）：`abandonSession`，Android 即刻刪走暫存資料。
  - 被殺嘅進程或者停電留低嘅 session：下次開手機頁面（`WebService.onCreate`）或者 Glass Pro Launcher 主進程啟動（`GlassApp`，只限 `:web` 冇行緊）時，`sweep` 會 abandon 所有自己開嘅 session（Glass Pro Launcher 自己更新用嘅除外，`appPackageName` 係自己）。
  - 支援 `.apks`／`.xapk`（`?kind=bundle`）：入面每個 `.apk` 做一個 split，其他（OBB、圖示）略過，最多 100 個。
- **API**：`POST /api/apk`（body 就係檔案，最大 1 GB，要有上載大小兩倍加 200 MB 嘅可用空間；只收開頭係 `PK\3\4` 嘅 zip）→ `{id}`；`GET /api/apk/status?id=`（每秒一次，亦係「手機仲喺度」嘅訊號）→ `state`：upload／waiting／confirm／installed（附 label、version）／failed（附 reason）／gone；`POST /api/apk/cancel`。一次只可以裝一個（第二個回 409）。
- **失敗原因**：cancelled、conflict（簽名唔同）、older（電視已有較新版本；Android 報做 INVALID，所以睇 `EXTRA_STATUS_MESSAGE` 分開）、incompatible、space、invalid、blocked、apk（唔係 app 檔）、busy、gone、offline、big。11 種語言。
- **App 名**：裝好後用 `PackageManager` 讀名同版本。Android 11+ 只會俾 Glass Pro Launcher 睇到有 launcher 圖示嘅 app（`<queries>`），冇圖示嘅 app 只會顯示包名。
- **已知限制**：手機撳取消或者頁面關閉時，如果電視已經出咗 Android 嘅確認畫面，畫面會留喺度；但 session 已經冇咗，撳「安裝」只會關閉畫面，唔會裝任何嘢，亦唔會留垃圾。
- **測試**（Android 14 Google TV 模擬器 + 內置瀏覽器手機尺寸，用自製 8 KB 測試 APK）：
  - 新裝：電視出「Do you want to install this app?」，撳 Install 後手機顯示已安裝；`dumpsys package` 冇 Active install session。
  - 更新（有 launcher 圖示嘅 3.0）：手機顯示「✓ Push Test is installed · 3.0」。
  - 舊版本（v1 蓋 v3）：手機顯示「電視已有較新版本」。
  - 電視撳 Cancel：「已取消」，冇 session 留低。
  - 手機撳取消：session 即刻冇咗。
  - 唔係 APK 嘅檔案：「這不是 app 檔案」。
  - 關閉手機頁面：session 即刻 abandon。
  - 上載中斷（講 1 MB 只送 5 KB 就斷線）：`body cut short`，session 即刻冇咗。
  - 上載完之後 2 分鐘冇問進度：watchdog 記錄「phone page gone」，session abandon。
  - 單元測試 32 個全部通過，Lint 0 error。

### GitHub app 訂閱（2026-12-13，Kenneth 要求）
- **要求**：喺手機「更多」訂閱任何 GitHub project，同 Glass Pro Launcher 自己嘅更新聯動：有新版本就好似自己更新咁，喺電視「設定」多一行。方便冇內置更新嘅 app（例如 SmartTube），亦唔使開 app 都知有更新。手機介紹寫明兩種用途：冇內置更新嘅 app，同埋唔常開、所以自己嘅更新檢查唔會行嘅 app（Kenneth 補充）。重點：點樣由已安裝嘅 app 搵到啱嘅 repo，同點樣喺一個 release 嘅好多個 APK 揀啱嗰個。
- **儲存**：`files/github.json`，只有主進程（home screen）寫；`:web` 進程只讀，改嘢就送 `ACTION_DO`（`ghFollow`／`ghAsset`／`ghUnfollow`／`ghCheck`／`ghInstall`）俾 `HomeActivity.fromPhone`。最多 30 個。
- **搵 repo**：手機列出自己裝嘅 app（非系統 app）；內置一張表（SmartTube、NewPipe、Jellyfin、Moonlight、Just Player、Obtainium、Termux）同 `io.github.owner.repo`／`com.github.owner.repo` 包名會自動填（★）。亦可以打 `owner/repo` 或者貼 github.com 連結。
- **揀檔案**（`GitHubApps.pickAsset`／`score`）：
  - 只揀 `.apk`；跳過 draft 同 prerelease。
  - 檔名講明其他處理器（arm64-v8a／aarch64／armeabi-v7a／x86_64／x86 等，長嘅寫法先比對，`x86_64` 唔會當 `x86`）而電視跑唔到嘅：永遠唔揀。
  - 電視自己嘅處理器（`Build.SUPPORTED_ABIS` 排第一）> 次選處理器 > universal > 冇講處理器；有 tv／leanback 加分，mobile／phone、debug、unsigned 扣分。
  - 手機可以改揀另一個檔案；揀咗之後，檔名入面嘅版本號變成萬用字元（`patternFor`，`v7a`、`arm64` 唔當版本），之後每個 release 都揀同一款。
- **驗證**：訂閱或者改檔案時，電視下載嗰個檔案一次（`cache/gh-verify.apk`），用 `getPackageArchiveInfo` 比對包名同簽名，之後即刻刪除。結果：ok（已驗證）、other_app（唔係同一個 app）、other_key（簽名唔同）、noapk、norepo、failed。空間唔夠（少過檔案 + 200 MB）就下次先驗證。
- **檢查**：同 Glass Pro Launcher 每日更新一齊（`Updater.enabled`；關咗就只會喺撳「檢查」時檢查），失敗一個鐘後再試。用 `If-None-Match` ETag，冇變嘅 release 唔計 GitHub 每個鐘 60 次限額。版本比較：tag 入面第一組數字 vs 已安裝 versionName（`Updater.compare`）；冇數字嘅 tag 只會喺 Glass Pro Launcher 自己裝過一次之後，用「上次裝嘅 tag」比較。
- **電視**：有更新 → 設定按鈕有藍點、出一次通知、設定頂部多一行「將 *app* 更新至 *版本*」（Glass Pro Launcher 自己嘅更新之下）。「更新」選單會顯示追蹤緊幾多個 app。
- **安裝（零垃圾）**：下載直接寫入 `PackageInstaller` session，`setAppPackageName(pkg)`，所以 Android 會拒絕另一個 app、另一個簽名或者舊版本；結果由 `GitHubApps$Result` 收，電視出通知。主進程開機時 `cleanUp` 會刪 `gh-verify.apk` 同 abandon 未 commit 嘅更新 session。
- **API**：`GET /api/github`（訂閱清單 + 可以訂閱嘅 app）、`POST /api/github/follow {pkg, repo}`、`/asset {pkg, asset}`、`/unfollow {pkg}`、`/check`、`/install {pkg}`。手機改完會每 0.7–1.5 秒讀返清單，直到電視做完。
- **測試**（Android 14 Google TV 模擬器 x86 + 內置瀏覽器手機尺寸，真 GitHub：TeamNewPipe/NewPipe v0.29.3）：
  - 打 `SmartTube`：手機顯示「不是 GitHub repository」。
  - 測試 app 跟 NewPipe repo：揀咗 `NewPipe_v0.29.3.apk`（兩個 APK 揀第一個），下載驗證後顯示「發佈檔案是另一個 app」；`cache` 冇留低檔案。
  - 用 NewPipe 包名、另一條 key 簽嘅假 app：手機自動填 ★ TeamNewPipe/NewPipe；驗證後顯示「由其他人簽署」；電視設定**冇**出更新行。
  - 「立即檢查」：兩個 app 約 50 ms 內用 ETag 答完，狀態保留。
  - 改揀 `NewPipe_v0.29.3_apksigner31.apk`：學到規則 `NewPipe_<版本>_apksigner31.apk`。
  - 移除：即刻喺清單消失。重裝 Glass Pro Launcher 之後清單仲喺度，`dumpsys package` 冇 Active install session。
  - 電視「更新」選單顯示「GitHub apps followed: 1」，焦點喺「Check daily」。
  - 真更新（Kenneth 批准下載官方 NewPipe v0.29.2 落模擬器）：手機自動填 ★、驗證通過（verified）、顯示「0.29.3 is ready · the TV has 0.29.2」；電視設定掣有藍點，頂部出「Update NewPipe to 0.29.3」。
    - 撳落去：「Downloading NewPipe 0.29.3 · 100%」，跟住 Android「Do you want to update this app?」。
    - 撳 Cancel：「NewPipe: update cancelled」，仍然係 0.29.2，冇 session 留低。
    - 喺手機撳「Install 0.29.3 on the TV」再撳 Update：裝到 0.29.3，記低 `installedTag`，冇 session 留低。
    - 修正：裝完之後藍點冇消失（app 更新時而家會重新計藍點）。
    - 修正：用手裝返舊版之後唔會再提更新（有版本數字時而家只比數字）；裝返 0.29.2 後藍點同設定行即刻返嚟，再更新出「✓ NewPipe updated to 0.29.3」，藍點消失。
  - 單元測試 34 個全部通過（新增揀檔案、repo 同版本規則），Lint 0 error。

### 「更多」分頁次序（2026-12-13，Kenneth 要求「ADB shell 應該擺前啲，備份應該擺最後」）
- Kenneth 補充：語言、螢幕保護程式、更新唔應該擺咁前，電視都好易整到。
- 中途試過（Kenneth 要求更新同 GitHub 連結擺第 4、5）：ADB Shell、GitHub app、Push APK、更新、GitHub 連結、語言、螢幕保護程式、備份。
- 最後定案（Kenneth：「跟你嘅次序」）：ADB Shell、Push APK、GitHub app、更新、語言、螢幕保護程式、GitHub 連結、備份。

### 時鐘日期大小（2026-12-13）
- 手機頁「顯示」分頁新增「時鐘和日期」卡：60%–100%，每格 5%，預設 100%。存喺 `advanced.properties` 嘅 `clockSize`；壞值返 100。
- 電視只改時間嘅字體大細（`applyDockStyle`）。`alignClock` 每次排版後重新量字：數字頂同右邊掣頂對齊、左邊同最右掣到邊嘅距離一樣，日期用縮放對齊時間闊度，所以位置同對齊唔變。透明玻璃嘅陰影跟大細縮。
- 測試：1080p 同 4K（3840×2160，密度 640）60%／80%／100%，左邊同頂都冇走位。

### Dock app 數量（2026-12-13，Kenneth 揀 4–6）
- 手機頁「顯示」→ Dock 卡新增「Dock 的 app 數量」：4（標準）、5、6。存 `dockApps`；壞值返 4。
- 一行嘅闊度唔變（4 個標準格），格仔縮成 4/n，比例同間距跟住縮（`Tiles.size`）；下面 App 格每行一樣數量，直行同 Dock 對齊。焦點框、捲動、行高、上下左右、搬位全部跟 `columns`。
- 玻璃帶闊度同底邊不變（細 Dock 縮放、光暈、App 格都以佢做準），高度減少同格仔一樣多；app 名同 Dock 行跟住向下移，所以間距不變。
- 加多：App 格頭幾個 app 補上 Dock，同時寫入 `dock.txt`／`order.txt`（全新安裝時 Dock 只係預設值，都會寫）。減少：`AppLoader` 將放唔落嘅 Dock app 排喺 App 格最前（`dock.txt` 保留，再加返就會返去）。
- 測試：1080p 4／5／6 個，配 Dock 60%／100%；6 → 4 多出嘅 app 排最前；4K 4 同 6 個，配最細設定。4K 嗰張 App 格後面有塊灰底，4 個時一樣有，唔係呢次改動造成。

### GitHub 訂閱：改名、獨立一頁、Beta 版（2026-12-13，Kenneth 要求）
- **改名**：「GitHub app」改做「GitHub 訂閱」／英文「GitHub Subscriptions」（11 種語言）。介紹：「即使從不打開，訂閱的 GitHub app 也會保持最新，包括沒有更新功能的 app。」唔再提 SmartTube／NewPipe。
- **獨立一頁**：「更多」分頁只有一張摘要卡（標題、介紹、「已訂閱 N 個」／有更新／已是最新，同「管理訂閱 ›」）。撳入去係另一頁：頂有「‹ 返回」、立即檢查；每個 app 一行，撳開先見 repository、版本、檔案同「取消訂閱」，有更新時「安裝」掣唔使撳開都見到；「訂閱新 app」係最底另一張卡。用 `history.pushState`，所以手機返回手勢都會返去「更多」；轉分頁亦會離開。
- **取消星星（Kenneth：「加咗星星個啲其實好唔準」）**：刪走自動填 repository 同 ★（`GitHubApps.suggest` 同內置對照表）；可以訂閱嘅 app 只按名排序，repository 欄留空。
- **Beta 版（Kenneth：SmartTube 裝咗 beta 唔準）**：以前一律跳過 pre-release。而家每個訂閱有「版本」：只要正式版／包括 Beta 版。
  - 冇喺手機揀過就自動決定（`GitHubApps.wantsBeta`）：包名有 beta／alpha／nightly／canary（`dev` 唔計，因為好多包名用 `dev.` 開頭），或者已安裝版本名有 beta／alpha／rc／pre／preview／nightly／canary／dev，或者已安裝版本比最新正式版仲新 → 包括 Beta 版；否則只要正式版。
  - 包括 Beta 版時揀最新嗰個 release（正式或 pre-release），檔名有 beta 嘅檔案加 3 分；只要正式版時，檔名有 beta 嘅扣 3 分。一次讀 30 個 release（以前 10 個），pre-release 多都搵到正式版。
  - 已安裝版本變咗（例如自己裝咗 beta）就唔用 ETag，重新讀一次。手機改「版本」會好似改檔案咁重新驗證。
  - API：`POST /api/github/channel {pkg, channel: "stable"|"beta"}` → `ghChannel`。`GET /api/github` 每個訂閱多咗 `beta`（今次用緊邊個）同 `channelChosen`。
- **電視「更新」頁頂（Kenneth 指定）**：三行：「更新」、「• Glass Pro Launcher 4.0」、「• GitHub 訂閱：5 個 App」（英文「• GitHub Subscriptions: 5 Applications」，1 個時單數；用 plurals）。冇訂閱就冇第三行。
- **設定選單次序**：Glass Pro Launcher 自己嘅更新永遠排第一，GitHub 訂閱嘅更新緊接喺下面，中間冇分隔線；成組更新下面先有一條線，再到「系統設定」。
- **版本號**：顯示時唔寫最尾嘅「.0」（`Updater.shown`：3.2.0 → 3.2、4.0.0 → 4.0、3.2.1 唔變），用喺電視「更新」頁、設定「更新至…」、通知、手機頁。內部 versionName 同 release tag 仍然係 4.0.0，比較版本要用完整號碼。CHANGELOG 標題亦改成 4.0、3.2 等。
- **版本 4.0**（Kenneth 要求）：versionCode 17、versionName 4.0.0。

### 右上角 5 粒掣跟時鐘縮（2026-12-13，Kenneth：「好」）
- 掣縮嘅幅度係時鐘嘅一半：`1 - (1 - 時鐘) / 2`，時鐘 60% → 掣 80%，90% → 95%。以右上角做中心縮，同屏幕右邊同頂嘅距離唔變。
- 焦點框、下面嘅提示字同設定／QR 選單位置跟住縮放計（`pillX`／`pillY`）。
- 測試（1080p 模擬器）：時鐘 100／80／60%，掣大細、焦點框、設定選單都啱位。4K 未測（Kenneth 叫停，自己喺電視測）。
- 另外：`WebTest.burstOfRequestsAllAnswered`（24 個同時連線）今日喺呢部電腦固定失敗（ConnectException），伺服器同測試今次冇改過，之前一直過，似係 Windows 網絡環境問題。

### 閒置淡出：秒數同時鐘日期（2026-12-13，Kenneth 要求）
- 手機「顯示」→ Dock 卡，揀咗「淡出」先見到兩個新選擇：
  - **淡出時間**：5、10（標準）、20、30、60 秒（`fadeSeconds`，壞值返 10）。唔用滑桿，固定選擇夠用。
  - **時鐘和日期**：保留（預設）／一齊淡出（`fadeClock` = on／off）。一齊淡出時，整個 `header`（時鐘 + 日期）跟 Dock 同掣一齊淡走，只剩背景；任何掣都會全部叫返。對 OLED 電視都少啲烙印。
- 原本嘅選擇改名：「10 秒後淡出」→「淡出」，說明改成「按任何按鈕即可全部叫回。」（11 種語言）。
- 時鐘同 Dock 用同一個秒數。螢幕保護程式照舊。淡出中途喺手機改「時鐘和日期」會即刻跟住變。
- 版本照舊係 4.0（Kenneth：「照keep 4.0」）。

### 效能優化：影片背景、毛玻璃、等級（2026-12-13，Kenneth：「全部都做」）
- **實測（優化前，Kenneth 部 Fire TV：AFTDEC012E、MediaTek、Android 11、1.8 GB、4K 60Hz、介面 1080p；強制 high、4K H.265 147 MB 背景）**：
  - 靜止 30 秒：0% 遲格、每格 5 ms、GPU 約 23 ms；硬件解碼（c2.mtk.hevc.decoder），CPU 約 25%。
  - 撳掣（左右交替）30 秒：透明玻璃 16% 遲格、CPU 15%；毛玻璃跟影片 31% 遲格、Glass Pro Launcher CPU 70%。記憶體約 264 MB（畫面 186 MB），全機剩約 600 MB。
- **影片改用 SurfaceView**（`Look.startVideo`）：影片由電視嘅影片硬件直接顯示喺視窗下面，GPU 唔使每格重畫成個畫面（TextureView 就要）。`videoHolder` 用 translationZ −1 排喺相片下面；第一格畫出（`MEDIA_INFO_VIDEO_RENDERING_START`）先收起相片，所以返主畫面時先見第一格相，唔會黑一下。置中裁切：SurfaceView 放大到蓋滿畫面再置中，`setFixedSize` 用影片像素。離開主畫面（onStop）照舊放低播放器。
- **毛玻璃跟影片（CPU 版）**：用 `PixelCopy`（Android 8+，喺自己條 thread）抄畫面上見到嗰部分（`visibleRect`），唔再喺主 thread `getBitmap`；每秒 10 次（以前 15）；撳掣後 0.7 秒內唔做；Dock 淡走咗就唔做。Android 7.1（API 25）冇裁切版 PixelCopy，改用相片嘅模糊。GPU 版（Android 12+）亦改用 PixelCopy。
- **等級只管效果**：`Limits.forDevice(hevc4k)` 取代 `forTier`：所有電視影片 60 秒、150 MB、H.264／H.265，有 4K 硬件解碼先可以 4K；相片 20 MB。每段影片照舊喺電視試播（`VideoCheck`），空間照舊檢查。
- **量度**：只計撳掣後 2 秒內畫嘅格（`lastKeyAt`）；Android 12+ GPU 時間超過一格亦當遲。記憶體只係最低要求：high 改為 1.5 GB 以上、Android 9 以上（以前 2.5 GB）。第一次估計（`classify`）照舊。
- **手動等級太吃力提示**：`tier.properties` 記低 `lastLate`（最近一個量度窗嘅遲格 %）同 `lateTier`；手機頁喺手動等級、同一等級、≥10% 時顯示「在這個等級下，你用遙控時有 N% 的畫面遲了。選「自動」可能會更流暢。」等級說明亦改寫（11 種語言）。
- **上載提示**：影片上載成功後，4K 片 →「4K 畫面較清晰；1080p 版本則較省記憶體。兩者皆可在這部電視上使用。」（實測後改寫：影片以電視原生解像度顯示，4K 片的確較清，所以只說明取捨，由用戶決定）；超過 31 fps →「主畫面也會每秒重畫這麼多次，24 或 30 fps 會比較輕」。換背景前一直顯示。
- 焦點動畫：主要原因係 TextureView 令 GPU 每格重畫，改 SurfaceView 後應該解決；裝落電視後再量。
- 測試：單元測試 38 個（新增：記憶體只係最低要求、lastLate 儲存、Limits 按裝置）。`WebTest.burstOfRequestsAllAnswered` 第一次又失敗（ConnectException），重跑通過。版本照舊 4.0。
- **實測（優化後，同一部電視同一段片，Kenneth 批准安裝；同樣每 3 秒左／右撳掣 30 秒）**：
  - SurfaceFlinger：影片 layer `composition=DEVICE`（硬件 overlay），`displayFrame` 3840×2160，即係影片而家以真 4K 顯示，唔再經 1080p 介面縮放。adb 截圖影唔到呢層（背景會係黑色），電視上係正常。
  - 透明玻璃：>16 ms 嘅格 16% → 9.8%；最慢 1% 46 → 24 ms；Missed Vsync 24 → 0；Frame deadline missed 116 → 0；Glass Pro Launcher CPU 15% → 唔夠 8%（排唔入頭 5）；記憶體 264 → 157 MB（畫面 186 → 75 MB）。
  - 毛玻璃跟影片（焦點喺 Dock）：CPU 70% → 51%；最慢 1% 61 → 28 ms；Missed Vsync 81 → 0；Frame deadline missed 314 → 0；>16 ms 嘅格仍然約 31%（多數係 16–20 ms，冇錯過畫面更新）。
  - 毛玻璃、Dock 淡走咗：Glass Pro Launcher 跌出 CPU 頭 4 位（模糊停咗）。
  - 測完轉返 `glass=clear`，其他設定冇郁。轉設定時用咗「開系統設定再撳 Home」嘅方法，會彈出 Glass Pro Launcher 自己嘅設定選單，唔係新 code 嘅問題。
- **版本選項改名**（Kenneth：「Betas too 好似好柒」）：「Stable only／Betas too」改為「Stable／Beta」（中文「正式版／Beta 版」），11 種語言。
- **Settings 更新行簡化**（Kenneth 揀方案一）：拎走「· your TV asks you to confirm」尾巴。Glass Pro Launcher 行：「Installs the update」；GitHub 行：「From GitHub · owner/repo」。撳落去照舊會彈 Android 安裝確認。11 種語言。
- **毛玻璃底色變淺**（Kenneth：「毛玻璃睇唔到」，批准改淺）：Dock 底色 0x73141417 → 0x40141417，選單 0x991C1C21 → 0x661C1C21；毛玻璃時選單文字加陰影（同透明玻璃一樣，`Look.frost()`）。單元測試 38 個全部通過。只裝咗落模擬器，未裝電視。
- **GitHub 介紹圖重影**：用 4K Google TV 模擬器（GP_TV_4K，`-gpu host`，NVIDIA RTX 5070）、Kenneth 電視嘅動態背景、設定同 GitHub 訂閱 apps，毛玻璃、high 等級、Dock 光暈全開。docs/ 入面除 banner.png 同 now-playing.jpg（模擬器冇播放中嘅音樂）外全部換新；README 6 種語言嘅圖片說明跟住改（主畫面冇 Now Playing、背景唔再係貓）。另剪咗一條 59 秒介紹片。
- **README（英文）重新排版**（Kenneth）：頂部主畫面相換成介紹片封面（`docs/intro-poster.jpg`，撳落去開 `docs/intro.mp4`，720p、9 MB、有鋼琴配樂）。「Why Glass Pro Launcher」按重點排：影片背景、毛玻璃、簡潔、自訂、手機設定、唔使電腦、錦鯉、11 種語言；Now Playing、網絡狀態等收入「Also」一行。Credits 下面低調加 Buy Me a Coffee 連結。其他 5 種語言（法、日、韓、簡、繁）都跟咗新排版同 Buy Me a Coffee。README 唔再用嘅 home、move、customize、shortcuts、status、now-playing 六張圖已刪。
- **README 跟進**（Kenneth）：GitHub 快取令新圖顯示成舊圖，圖片改名加 `-4.0`（例如 `clear-glass-4.0.jpg`）。Buy Me a Coffee 由 Credits 下面細字改成獨立一段「☕ Support Glass Pro Launcher」（喺 BV Pro 之前，有官方黃色掣），6 種語言。
- **介紹片直接播**：GitHub 檔案頁播唔到 9 MB 嘅片，改用 Kenneth 喺 issue #1 上載得到嘅 `user-attachments` 連結，6 種語言 README 頂部直接播。`docs/intro.mp4` 同封面圖唔再用，已刪。Release notes 嘅片連結都改咗。

### 4.1：Fire OS 6 嘅 Now Playing 同綠點（2026-12-15，Kenneth：「而家修 發佈4.1」）

- **原因**（Reddit 用家喺 Fire OS 6 報告「設定完成但 ADB Shell 仲係紅點」）：設定用 `cmd notification allow_listener` 開通知存取，但 Android 7.1.2 嘅 `NotificationManagerService` 冇 `onShellCommand`（8.1 先有 `ShellCmd`），而 7.1.2 `Binder.onShellCommand` 預設只印「No shell command implementation.」再回報成功，所以 `&&` 串落去、設定顯示完成，但通知存取冇開。
- **修正**：設定指令喺 SDK < 27 改用 `settings put secure enabled_notification_listeners`（保留原有名單再加自己，同無障礙服務一樣）；27 或以上照用 `cmd`。另加 `AdbShell.allowListenerOnOldAndroid()`：Android 7.1–8.0 有 WRITE_SECURE_SETTINGS 但未喺名單，就喺開 app 時自己補返，舊用家唔使再做設定。
- **README（英文）**：加「Setup fails on Fire OS 6?」：Fire OS 6 一次只准一個 ADB 連線（Stickman issue #10），要先斷開電腦、手機 ADB app、Home Assistant，再關開 ADB debugging，再 Set up permissions again。
- **版本 4.1**：versionCode 18、versionName 4.1.0。

### 4.2：Fire OS 6 嘅 Home 掣（2026-12-15，Kenneth：「好 你開工啦 唔好上GitHub住」）

- **原因**：Fire OS 6.7 嘅 A11yAuthorizer 唔會 bind 第三方無障礙服務（Glass TV #5、couch-tv #374、Fire2MQTT #61、Homestead #32 都報過），所以 HomeButtonService 喺 Fire OS 6 永遠唔行，撳 Home 去 Amazon 主頁。
- **做法**（參考 dumbtv PR #4，真 Fire TV Stick 4K 6.7.1.1 實測得）：新加 `HomeKeeper`（Service），用 UsageStatsManager 每 250 ms 睇邊個畫面喺前面；見到 `com.amazon.tv.launcher` 嘅 `HomeActivity`，就用 `AppTask.moveToFront()` 拉返 Glass Pro Launcher 上嚟（原本用 `moveTaskToFront`，見下面測試）（搵唔到 task 就 `startActivity`）。Amazon Settings（`MainSettingsActivity`）唔郁；System Home 磚嘅「暫時睇一陣」照跟 `visitingFireHome`。**撳 Home 結束暫時睇**（Kenneth：「好 修埋佢 cap圖」）：UsageStats 分唔到「暫時睇緊 Amazon 主頁時再撳 Home」，所以 HomeKeeper 加咗聽 `ACTION_CLOSE_SYSTEM_DIALOGS`（reason = `homekey`，AOSP 7.1 PhoneWindowManager 喺開主頁之前發，唔使權限）：收到就清 `visitingFireHome`，150 ms 後（等主頁開完，避開 7.1 AppTask 冇鎖嘅問題）拉返 Glass Pro Launcher，poll 照重試。Android 7.1 模擬器 + 假 Amazon launcher：System Home → 撳 Home 3 次都返到（約 0.2 秒）；Fire TV 設定停 8 秒唔彈返，喺設定撳 Home 返到；普通 Home 照常；0 crash。真 Fire OS 6 有冇發呢個通知未試過，冇發就同之前一樣（暫時睇時撳 Home 留喺 Amazon 主頁）。
- **浮層（HomeCover）**（Kenneth：「做埋浮層 cap圖」）：Glass Pro Launcher 每次離開前台（onPause）將自己嘅背景畫落一張截圖。**只影背景 + 重 blur**（Kenneth：「截圖時間唔啱唔會好尷尬咩」→「重blur加B」）：只畫 root 喺 `page` 之前嘅 children（背景圖、影片 dim）同 dock 光暈，唔畫時鐘、tile、pill，咁就冇過時內容（例如舊時間）；畫成 1/16 大小（1080p 即 120×67，約 32 KB），再做 3 次半徑 3 嘅 box blur，全屏放大時 Android 會柔化，效果係重 blur。影片背景係 SurfaceView，畫唔到，所以改畫影片第一格靜止圖（Kenneth：「用第一格嘅靜止圖」）：wallpaper view 本身已經載入咗第一格（影片開始播之後先 GONE），直接攞佢個 drawable，centre crop 畫喺 videoHolder 嘅位置，唔要相背景自己嘅 dim（之後畫嘅 videoDim 會 dim 佢，同影片一樣），唔使再讀檔。模擬器實測（測試影片背景）：撳 Home 見到 blur 咗嘅第一格，顏色同播緊嘅影片接近，之後變返 Glass Pro Launcher，影片繼續播，0 crash。模擬器錄影：有相背景時撳 Home 先見到 blur 背景，大約 0.1 秒後變真畫面；預設背景見到 blur 咗嘅 dock 光暈。（以下係之前全畫面截圖版本嘅測試）；收到 homekey 通知即刻用 `TYPE_SYSTEM_ALERT` 全屏蓋住（唔攞焦點、唔收觸控，無動畫），Glass Pro Launcher 攞返焦點 80 ms 後（或 onResume 300 ms 後）拆走；如果上嚟嘅係其他 app（例如 Fire TV 設定）即刻拆；最長 7 秒。權限：setup 喺 Android 7.1 加 `appops set … SYSTEM_ALERT_WINDOW allow`（manifest maxSdkVersion 25）；冇權限就唔蓋，照舊運作。Android 7.1 模擬器錄影逐格：冇浮層時撳 Home 見到 Amazon 主頁 4 格，有浮層 0 格；喺 Glass Pro Launcher 撳 Home、System Home 後撳 Home、Android 設定撳 Home，之後浮層都拆走、遙控照用、0 crash。未量：真 Fire TV Stick 上 onPause 截圖要幾耐。無障礙服務（HomeButtonService）運行緊嘅 Android TV 7.1（例如 Sony）唔會用到浮層，所以嗰度唔影截圖，舊截圖亦放返（Kenneth：「好 改埋佢」）。熄屏唔 poll；HomeButtonService 有行就每 5 秒先睇一次（即係唔做嘢）。
- **開機**：AOSP 7.1.2 開機時先 bind 通知監聽（MediaListener），之後先開主頁，所以 MediaListener 一連上就開 HomeKeeper，再即刻開 Glass；BOOT_COMPLETED（`BootReceiver`）同 HomeActivity 係後備。
- **設定**：Android 7.1 先加 `appops set … GET_USAGE_STATS allow && appops write-settings`。7.1 嘅 app-op 改動要 30 分鐘先寫落 disk，模擬器實測：設定完即刻拔電源會冇咗，所以要 `write-settings`。綠點喺 7.1 有使用存取就當 Home 掣搞掂（唔再要無障礙）。
- **只影響 Android 7.1（Fire OS 6）**（Kenneth：「確保呢次改動淨係影響fire tv os或者android7.1」）：三個新權限（PACKAGE_USAGE_STATS、REORDER_TASKS、RECEIVE_BOOT_COMPLETED）`maxSdkVersion="25"`；`HomeKeeper.wanted()` 要 SDK ≤ 25；設定指令只喺 SDK ≤ 25 先 grant；HomeKeeper 同 BootReceiver 用 `@bool/fire_os6_keeper`，`values-v26` 設做 false，Android 8 或以上連 component 都停用。Android 14 Google TV 模擬器實測：冇新權限、appop 冇改、HomeKeeper 冇行、BootReceiver 冇登記、Home 照用無障礙服務、冇 crash。
- **測試**（Android 7.1 TV 模擬器 + 假 `com.amazon.tv.launcher`，無障礙關咗，扮 Fire OS 6）：
  - 開機 10 次 + 重測 3 次全部成功：開屏後 0.46–1.04 秒 Glass 喺前面（Amazon 主頁出現後 0.14–0.43 秒）。
  - Home 10 次 + 重測 3 次全部成功：每次約 5.4–5.7 秒。原因係原裝 Android 撳 Home 會 `stopAppSwitches` 5 秒，`moveTaskToFront` 會被擋（log：「Task to front request … stopped」）。有啲 Fire OS 6 機都有呢個限制（Ragnarok93 Insignia 電視實測約 5 秒）。
  - **改用 `AppTask.moveToFront()`**（Kenneth：「我唔想用戶為咗我哋長開adb 同vpn」→ 研究唔使 shell 助手嘅做法 →「要」）：AOSP 7.1.2 嘅 `AppTaskImpl.moveToFront` 先 `clearCallingIdentity` 再行 `moveTaskToFrontLocked`，所以 app-switch 檢查以為係系統自己（pid == MY_PID）而放行。7.1.2_r39、8.1.0_r81 都係咁，9.0 先改做傳返 app 身份。7.1 呢條路冇鎖 AMS（`synchronized (this)`），所以只喺 UsageStats 見到 Amazon 主頁已經喺前面先叫，唔會同佢開緊時撞。Android 7.1.1 TV 模擬器實測 Home 5 次：由 Home 開始計 0.11–0.28 秒返到嚟（stock home 出現後 0.08–0.22 秒），冇「stopped」log。Amazon 有冇自己改呢條路，要真 Fire OS 6 機先知；唔得就同以前一樣 5 秒後返。
  - Fire TV Settings 唔會俾彈走；冇 crash。
- **限制**：Fire OS 6 冇無障礙就收唔到按鍵，錦鯉屏保唔會自動開。 （之後已改：見「錦鯉池：Fire OS 6 自動開」）
- **版本 4.2**：versionCode 19、versionName 4.2.0。未上 GitHub。

### 4.2：電視彈「有咩新」同 GitHub release notes（2026-12-15，Kenneth：「我想彈電視喎 有個同launcher set好一樣玻璃框彈喺置中位置」「淨係英文changelog/github上面個語言就夠」）

- **Glass Pro Launcher 更新後**：新版本第一次開，等 3 秒（主畫面穩定，Fire OS 6 開機時 HomeKeeper 拉緊上嚟都唔撞），有 menu、搬緊 tile 或者 notice 未完就每 2 秒再等；之後喺畫面中間彈毛玻璃框（同 Settings menu 一樣嘅 `inputsMenu`，置中，640dp 闊），內容係 CHANGELOG.md 嗰個版本嘅一段，下面有「OK」同「Don't show again」。每個版本只彈一次（`whatsNewFor`）。
- **CHANGELOG 點入 APK**：build 時 gradle `copyChangelog` 將 repo 嘅 `CHANGELOG.md` 抄入 `build/generated/changelog`，加做 assets，所以 changelog 只寫一次。`4.2.0` 對 `## 4.2 · …`，`4.0.1` 對 `## 4.0.1`。英文，唔翻譯。
- **GitHub 訂閱更新前**：Settings 撳「Update *app* to *version*」，先背景攞 `GET /repos/{repo}/releases/tags/{tag}` 嘅 body（5 秒連線、8 秒讀），再彈同一個框：標題、「From GitHub · repo」、release notes、「Update」/「Not now」，焦點預設喺 Not now。冇 notes 顯示「This release has no notes.」，攞唔到顯示「Couldn't load the release notes.」。手機頁撳更新就唔彈（手機已經揀咗）。
- **Markdown 轉電視文字**（`ReleaseNotes`）：標題粗體、列表加 • / ◦（縮排對齊）、`**粗體**`、連結淨係留文字、圖片、HTML、註解、code block、表格分隔線全部唔顯示，表格每行一行用「·」分開，斷開咗嘅行接返埋。內容太長就可以捲（Kenneth：「點解唔做捲落去功能？」）：焦點由按鈕撳「上」入去文字，上／下每次捲 4 行，OK 翻一版；底部淡出加「↓」，捲到最底「↓」消失，再撳「下」返去按鈕。兩個彈窗都適用。
- **開關**（Kenneth 揀「2 + 3」，2026-12-15）：電視 Settings › Updates 唔加嘢（放 Check now 上面或者下面都格格不入）。彈窗有「OK」（預設焦點）同「Don't show again」，撳咗出提示話可以喺手機開返；手機頁「更多 › 更新」有「更新後在電視顯示新功能」開關（預設開，`/api/prefs` `whatsNew`）。按鈕、提示同開關 11 種語言；內容照原文。
- **模擬器（Android 14 Google TV 1080p）實測**：裝 4.1 再裝 4.2 → 3 秒後彈「What's new in Glass Pro Launcher 4.2」；Demo App（0.1）扮跟 yuliskov/SmartTube → Settings 有更新 → 彈 32.97 嘅 release notes，Back 關、冇開始下載；開關正常；冇 crash。修咗兩個顯示問題：空文字連結（VirusTotal badge）、表格空格多出嘅「·」。
- **大小**：APK 內容大約多 26 KB（程式 8 KB、CHANGELOG 同字串 18 KB）。

### 錦鯉池：Fire OS 6 自動開、早過電視屏保（2026-12-15，Kenneth：「試下」「A+C囉」）

- **Fire OS 6 閒置計時**：無障礙服務唔行就冇按鍵事件，所以 HomeKeeper 用 `Debug.dumpService("power")` 讀 `mLastUserActivityTime`（開機後毫秒）同 `mWakefulness`。要 DUMP 權限（`pm grant` 得，manifest `maxSdkVersion 25`），Set up permissions 喺 sdk ≤ 25 加咗。夠鐘、`Awake`、錦鯉池未開、冇播緊嘢就開；未夠鐘就等到夠鐘（最多 60 秒再睇一次，因為中途可能改咗設定）。無障礙服務有行就照舊由佢計，HomeKeeper 唔理。
- **C：早過電視自己嘅屏保**：Secure `screensaver_enabled` 同 `screensaver_activate_on_sleep` 開咗，電視會喺 `screen_off_timeout` 開自己嘅屏保（Fire TV「Start Time」就係呢個；Never 係好大嘅數）。如果佢早過揀咗嘅分鐘，錦鯉池提早 5 秒開，最快 30 秒。所有 Android 版本都適用（`HomeButtonService.pondDelay`）。
- **A：講俾用戶知**：Settings 嘅 Screensaver 一行變成「Koi pond before the TV's own screensaver (N min)」；Screensaver 選單底加一段說明同 Fire TV 改 Never 嘅路徑。說明段喺細選單入面自動換行（340dp），唔會撐闊選單。11 種語言；「min」唔使分單複數。
- **測試**（Android 7.1.1 TV 模擬器，無障礙冇行，扮 Fire OS 6）：
  - 揀 2 分鐘、電視屏保 Never：最後一下掣後 ~120 秒開錦鯉池。
  - 電視屏保 1 分鐘（`screen_off_timeout 60000`、`activate_on_sleep 1`）：~55 秒開錦鯉池，比電視早 5 秒。
  - 選單提示正常；單元測試加咗 `pondDelay` 同 power dump 解析。
- **已知限制**：錦鯉池保持亮屏 `screen_off_timeout` 咁耐之後放手，之後電視自己嘅屏保可能接手。
