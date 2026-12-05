# v2c 待辦清單

> 每項對應 `cards/` 中的一張任務卡；波次與平行規則見 `cards/README.md`。完成就勾選；檢查點未通過不進下一階段。🧑 項目見 `human-checklist.md`。

## Phase 0 — 技術驗證
- [x] W0 T0.0 開發環境腳本、workspace、`v2c-core` 介面與設定格式、測試音檔說明（🧑 需你核准）
  - [x] `tools/setup-dev.ps1`（已通過 PowerShell 語法檢查，未執行）
  - [x] workspace 與 5 個 crate 骨架、`v2c-core` 介面、`config.rs` 完整設定與預設值、單元測試
  - [x] `tests/fixtures/audio/README.md` 與 11 個期望文字檔
  - [x] 2026-11-09 驗證：rustc 1.99.1、CUDA 13.5；`cargo build`、`cargo test`（14 項通過）、`cargo clippy -D warnings`、`cargo fmt --check` 全部通過
  - [x] 🧑 你審查介面後合併（2026-11-09 核准）
- [ ] W1 T0.1 Breeze-ASR-25 轉 GGML＋量測（≤ 1.2 秒、繁體、英文保留、純英不被翻譯）＋ VRAM 實測
  - [x] 程式已合併（2026-11-09）：`BreezeAsr`、轉檔腳本、`transcribe`/`bench`（含 PASS/FAIL 判定、簡體字偵測）；CPU 與 CUDA 版皆可編譯
  - [x] 錄音（你）、轉檔、量測（agent，2026-11-09）：q5_0 平均 860 ms／最大 961 ms、CER 2.9%、無簡體字、英文未被翻譯；預設 q5_0；Breeze 改為直接以 zh 解碼（省約 290 ms）。見 `spike-results.md`
  - [ ] 🧑 VRAM 實測（Breeze＋LM Studio 四種組合）、AMD 內顯
- [ ] W1 T0.2 熱鍵狀態機＋Windows 掛勾
  - [x] 程式已合併（2026-11-09）：狀態機 30 個測試涵蓋第 3 節每一列；掛勾忽略 v2c 自己注入的按鍵
  - [ ] 🧑 `hotkey-test` 實機按鍵
- [ ] W1 T0.3 注入計畫＋SendInput
  - [x] 程式已合併（2026-11-09）：`plan()`、`SendInputInjector`（注入標記、部分失敗時放開 Shift）、前景 App 偵測
  - [ ] 🧑 5 個 App 實機 `inject-test`
- [ ] **檢查點 0**：結果寫入 `spike-results.md`（你已同意 Phase 1 平行開發，實測失敗時回頭修）

## Phase 1 — Windows MVP
- [ ] W2 T1.1 最小可用路徑（≤ 1.5 秒、預錄緩衝）
  - [x] 程式已合併（2026-11-09）：Tauri v2＋Svelte 5 桌面 App、controller、recorder（0.5 秒預錄、裝置重開）、`Pipeline::run`、zh_tw（ferrous-opencc s2twp，保護已是繁體的文字）、CSP、日誌不含文字的測試
  - [x] 整合：`run_with_fallback`＋結構化注入錯誤、SenseVoice 自動切換、GPU guard 輪詢、LLM 接上、麥克風 watchdog、設定熱重載、正常結束（整合，2026-11-09 合併）
  - [ ] 🧑 實機說話測試與延遲（見 human-checklist）
- [ ] W3 T1.2 剪貼簿貼上＋還原
  - [x] 程式已合併（2026-11-09）：原生 Win32 備份／還原所有 HGLOBAL 格式、不進 Win+V 歷史、`run_with_fallback`、VM 類 App 預設走貼上
  - [ ] 🧑 實機剪貼簿測試（見 human-checklist）
- [ ] W3 T1.3 浮動標籤＋系統列
  - [x] 程式已合併（2026-11-09）：不搶焦點、滑鼠穿透的浮動標籤（直接以 Win32 顯示）、系統列選單、主視窗關閉改為隱藏
  - [x] 整合：overlay 載入後重送、設定即時生效、結束時收尾（整合，2026-11-09 合併）
  - [ ] 🧑 實機確認（見 human-checklist；若標籤完全看不見，回報給 agent：WS_EX_LAYERED 問題）
- [ ] W3 T1.5 LM Studio 輕度潤飾（含潤飾 ≤ 2.5 秒）
  - [x] 程式已合併（2026-11-09）：`OpenAiCompatLlm`、潤飾／翻譯提示詞（逐字稿包標籤防注入）、規則式去贅字；pipeline 已接上
  - [x] 整合：桌面建立 LLM、LM Studio 每 10 秒存活檢查（沒開時直接去贅字）、長篇口述逾時依字數放寬（整合，2026-11-09 合併）
  - [ ] 🧑 LM Studio 實測（見 human-checklist）
- [ ] W4 T1.4 雙擊免持模式
  - [x] 接上 controller：雙擊開始、單擊結束、上限自動結束並提示、Esc 取消、標籤顯示「免持」（整合，2026-11-09 合併）
  - [ ] 🧑 口述 1 分鐘以上實測
- [ ] W4 T1.7 雲端 providers（≤ 3 秒，失敗退回地端）
  - [x] 程式已合併（2026-11-09）：OpenAI／Gemini／相容端點 ASR、Gemini／Claude LLM、`SecretStore`（keyring-core）、`route::resolve`、`test_connection`、不轉址的 `CloudHttp`
  - [x] 整合：依 route 建立 provider、雲端失敗退回地端、啟動時安裝 Windows 認證管理員 store（整合，2026-11-09 合併）
  - [ ] 🧑 用自己的金鑰實測至少一家（可選）
- [ ] W4 T1.10 SenseVoice-Small CPU 備援
  - [x] 程式已合併（2026-11-09）：`SenseVoiceAsr`（`sensevoice` feature，sherpa-onnx 2.0.1 shared）、`select::pick`；CPU 約 0.4 秒／10 秒音檔（TTS 測試）
  - [x] bench 對 ASR 輸出先過 `zh_tw` 再算 CER（overlay follow-ups，2026-11-09）
  - [x] 真人錄音 bench（2026-11-09）：平均 219 ms、CER 8.6%；「后」→「後」已修
- [ ] W5 T1.6 中翻英
  - [x] 右 Ctrl+Shift 走 `TranslateZhToEn`；沒有 LLM 時提示「中翻英需要 LM Studio 或雲端服務」（整合，2026-11-09 合併）
  - [ ] 🧑 實機說 5 句中文確認譯文
- [x] W5 T1.9 輸入紀錄（DPAPI 加密、7 天、不記錄的 App、日誌不含文字）— 2026-11-09 合併：SQLite＋DPAPI、200 筆、每小時清除、只有主視窗能呼叫、重新輸出只打進先前的視窗
- [ ] W5 T1.10b VRAM 管理
  - [x] 後端已合併（2026-11-09）：`GpuGuard`（遲滯、實測用量、退避）、NVML `GpuMonitor`、全螢幕偵測、`docs/local-setup.md`
  - [x] 接上 controller（每 5 秒輪詢、讓路／恢復提示）（整合，2026-11-09 合併）
  - [ ] 設定頁即時使用條（T1.11）
  - [ ] 🧑 實機讓路測試（見 human-checklist）
- [ ] W6 T1.7b 「新增雲端服務」精靈＋`docs/cloud-setup.md`
  - [x] 程式已合併（2026-11-09）：七步精靈、服務列表（測試／修改／移除）、金鑰只顯示末 4 碼、換主機不沿用舊金鑰、寫檔失敗還原金鑰、`docs/cloud-setup.md`
  - [ ] 🧑 用真實金鑰照 `docs/cloud-setup.md` 走一遍（可選，見 human-checklist）
- [ ] W6 T1.8 個人詞庫
  - [x] 程式已合併（2026-11-09）：`Vocab` 檔案、ASR initial prompt（詞彙在前、基本句在後、72 字上限）、潤飾／翻譯 1000 字上限與清理、詞庫頁、CLI `--vocab`
  - [x] pipeline 讀入詞庫、監聽 `v2c:vocab-changed`（整合，2026-11-09 合併）
  - [ ] 🧑 加入 5 個常用詞實測
- [ ] W7 T1.11 設定視窗、首次啟動、NSIS 安裝檔、README（Defender 實測）
  - [x] 程式完成（2026-11-09，分支 `t1.11-settings-installer`）：設定頁（含 VRAM 使用條）、開機自動啟動、初次設定與模型下載（續傳、SHA-256、`models.json`）、只有主視窗能呼叫指令的 ACL、NSIS 安裝檔（只裝給目前使用者）、隨附 cuBLAS 與 VC++ 執行階段、README；在建置機上用 Defender 掃描沒有發現威脅
  - [x] 審查修正：只允許一個執行個體、沒有模型或剛重啟時一定顯示主視窗、匯入與下載的暫存檔分開、manifest 一定要有 size、README 用字（2026-11-09 合併，a38f3fe）
  - [ ] 延後處理：熱鍵錄製（平台層目前只支援右 Ctrl，所以只顯示不能改）；下載模型後改用重新啟動，等之後新增 `Engine::rescan_models()`；Breeze 下載網址等你上傳到 Hugging Face
  - [ ] 🧑 Sandbox 乾淨安裝、實機安裝、Defender、VS 授權確認（見 human-checklist）
- [ ] W7b T1.12 TEA-ASR-1.1 第三個地端語音辨識引擎（設定頁可選）
  - [x] 程式完成（2026-11-11，分支 `t1.12-tea-asr`）：`LocalAsr::TeaAsr`（`tea_asr`）、transcribe.cpp 0.4.1（CUDA＋shared DLL，和 whisper-rs 同一個執行檔共存）、`select.rs` 新規則與測試、VRAM 管理沿用 Breeze 規則、30 秒切段、`v2c-cli bench --asr tea`、設定頁選項與模型下載、`models.json`、安裝檔附 `transcribe.dll`＋`ggml*.dll`、`docs/local-setup.md`
  - [x] 追加（2026-11-11）：同一時間只載入一個辨識模型（`local_asr.rs` 單一槽位，先卸載、確認釋放再載入；讓路時 SenseVoice 暫代、恢復後換回；不再常駐 SenseVoice），含「任一時刻最多一個模型」測試
  - [x] 實測：fixtures 平均 CER 1.0%（Breeze q8_0 3.6%）、每段約 240 ms（Breeze 693 ms）、VRAM 載入後約 2.0 GB／辨識時約 2.6 GB
  - [x] 併入 W7b 整合分支（T1.13／T1.14）後補齊：兩個引擎選單都有「TEA-ASR-1.1（NVIDIA 顯示卡）」、「目前使用中」與「測試」支援 TEA 與單一模型（切換中、閒置卸載、暫代原因）、初次設定的 TEA 名稱與說明、VRAM 條依目前 GPU 引擎估計、`docs/build-guide.md` 的 `/utf-8`
  - [ ] 🧑 實機聽寫驗收（見 human-checklist）
- [ ] W7b T1.13 自訂相容端點別名（沒填顯示 custom）
  - [x] 程式完成（2026-11-11，分支 `t1.13-cloud-alias`，審查通過）：`[[cloud]] name`（只限自訂相容端點，去空白、最多 32 字、不可與其他服務的名稱或代號重複）、精靈第 2 步「名稱（選填）」、服務清單「重新命名」、清單／用途摘要／設定頁用途選單顯示名稱、`docs/cloud-setup.md`
  - [ ] 🧑 替現有的 `custom`、`custom-2` 取名並確認各畫面（見 human-checklist）
- [ ] W7b T1.14 設定頁：儲存按鈕、目前使用中、直接選地端辨識引擎、地端語音模型測試
  - [x] 程式完成（2026-11-11，分支 `t1.14-local-route-test`，審查通過）：設定改為草稿＋「儲存」（`settings_preview` 驗證、`settings_apply` 一次寫入，未儲存欄位標示、離開前詢問、外部變更時可選重新載入或保留草稿）；「目前使用中」（`settings_runtime_status`）；語音辨識選單分成三個地端選項＋雲端；地端語音模型「測試」（`settings_test_local_asr`，不回傳辨識文字）；移除 LM Studio 區塊與 `settings_test_lm`
  - [ ] 🧑 安裝新版後實機操作（見 human-checklist）
- [ ] W7c T1.15 每個雲端服務各自的語音辨識逾時（Breeze-ASR-25／TEA-ASR 建議 8000）
  - [x] 程式完成（2026-11-11，分支 `t1.15-asr-timeout`）：`[[cloud]] asr_timeout_ms`＋`CloudService::asr_timeout()`（沒填用 `[timeouts] asr_cloud_ms`），實際辨識（`providers.rs`）與測試連線都用它；精靈第 4 步「語音辨識逾時（毫秒，選填）」、快選「Breeze-ASR-25 建議 8000」「TEA-ASR 建議 8000」「用預設」、模型名稱含 breeze／tea 時提示；範圍 1000～60000、空白移除欄位（toml_edit 保留註解）；服務清單顯示「辨識逾時 N ms」；`docs/cloud-setup.md`、`docs/lan-server-guide.md`、`tasks/plan.md` 第 6.2 節
  - [ ] 🧑 Breeze-ASR（`:8002`）按建議 8000 實測不再退回本機；TEA-ASR 依日誌 `asr_ms` 回報再調整建議值（見 human-checklist）
- [ ] **檢查點 1**：日常使用一週，問題記在 `dogfood-windows.md`

## Phase 2 — Android
- [x] T2.0 依 2026-11-12 的決定改寫 Phase 2 文件（`v2cplan.md` Android 各列與模型分工、`tasks/plan.md` 第 8 節、卡片 T2.1～T2.6、分派流程）：只有語音輸入＋中翻英、沒有設定頁；系統辨識＋本機模型＋區網 TEA／Breeze 融合；Typeless 式操作；Android 16／17；原 T2.7（預設組態搬進 core）取消
- [ ] W8 T2.1 語音鍵盤 IME 最小路徑（Typeless 式大麥克風＋系統辨識）— 2026-11-12 合併進本機 main（審查 3 輪通過；26 項單元測試）；裝置端辨識不支援 zh-TW 時改用一般系統辨識並請使用者重說；🧑 待辦：側載手機實測（LINE、Chrome；回報機型與 Android 版本；若手機的裝置端辨識沒有中文，確認第一句提示「請再說一次」、第二句起正常）
- [ ] W8 T2.3 v2c-ffi（uniffi＋cargo-ndk；`choose_asr`、`load_lan_services`、`transcribe_pcm`、`translate`）
  - [x] Rust 端完成並合併進本機 main（2026-11-12，你核准）：uniffi 0.32 proc-macro、同步 FFI＋內部 tokio；`transcribe_pcm(pcm_le: ByteArray, rate, service_id)`；`cargo test -p v2c-ffi` 21 項（含路由表每列、強制來源不靜默改用、逾時、空白翻譯）、clippy、fmt 通過；Gradle／綁定／assets／R8 接線步驟在 `crates/v2c-ffi/ANDROID.md`
  - [x] Gradle 接線已寫好並合併（2026-11-12，與 T2.5 一起）：`cargoNdk`、`generateUniffiKotlin`（輸出 `app/build/generated/uniffi`）、`copyPresets`（原樣複製 TN／RD 到 `assets/presets`）、JNA 5.19.1 `@aar`（Maven Central 最新版，已查證）、`proguard-rules.pro`（R8 仍關閉，規則備好）；`-Pv2c.skipRust=true` 可略過 cargo 工作
  - [x] 2026-11-13 Linux 驗證：`cargo ndk` 建置、`assembleDebug`、`zipalign -c -P 16`、模擬器上 Kotlin 呼叫 `to_zh_tw`／`transcribe_pcm`／`translate` 成功
  - [ ] 🧑 安裝 Android Rust 工具（見 human-checklist）
- [x] W9 T2.2 退格與換行 — 已合併（2026-11-12，你核准與 T2.6 一起合併）；長按加速與 imeOptions 判斷為純 Kotlin 並有單元測試
  - [ ] 🧑 實機測試（見 human-checklist Phase 2：LINE、Chrome、Gmail）
- [ ] W9 T2.6 手機本機模型（sherpa-onnx；候選比較）— 已合併（2026-11-12，你核准）：程式、下載狀態機、測試、比較工具；第 3 輪審查通過（Windows 上曾建置通過；Linux 上的最後修正 2026-11-13 已建置並通過單元測試）；待人工：實機跑比較工具、定案預設模型（見 docs/android-local-model.md）
  - [ ] 🧑 手機比較候選模型並決定預設
- [ ] W10 T2.4 區網偵測、辨識路由、來源小圖示、中翻英鍵 — 已合併（2026-11-12，審查 2 輪通過）；程式與純 JVM 單元測試已寫（LAN 偵測快取／重測、路由與退回、來源選單狀態、30 秒切段、中翻英）；2026-11-13 在 Linux 建置、單元測試、模擬器冒煙測試通過
  - [ ] 🧑 公司 Wi-Fi／VPN 與行動網路下實機測試（見 human-checklist）
- [ ] W10b T2.5 release APK 與安裝說明
  - [x] 腳本與文件已寫好並合併（2026-11-12，審查 2 輪通過）：`tools/build-android.sh` 與 `tools/build-android.ps1`（`--check`／`-Check`；沒有 `keystore.properties` 時印 `keytool` 指令並停止）、release 簽署設定（讀 git-ignored 的 `keystore.properties`）、`docs/android-install.md`、README Android 段落；`.sh` 2026-11-13 在 Linux 以拋棄式金鑰完整跑通；`.ps1` 待 Windows 實跑
  - [ ] 🧑 產生簽署金鑰、跑腳本取得 APK、側載照 `docs/android-install.md` 操作一遍
  - [x] 2026-11-13 Windows：`tools\build-android.ps1` 第一次實跑即通過（不用修改）；簽署金鑰由 agent 代為產生（你決定自用）；`releases\v2c_0.1.0_android.apk` 已側載到 Galaxy S23（SM-S9180，Android 17）
- [x] 2026-11-13 Phase 2 範圍擴充（文件）：手機也要串接雲端服務做語音辨識與中翻英；自動順序 區網 → 雲端 → 手機本地（`v2cplan.md` Android 各列、`tasks/plan.md` 第 8.1／8.3 節、卡片 T2.7、T2.8）
- [x] W10c T2.7 FFI 雲端服務（`set_cloud_services`、`test_connection`、`choose_asr` 加雲端）（2026-11-13 經使用者核准合併進 main；另加：服務代號前後有空白直接拒絕、每個服務可設 `asr_timeout_ms`）
- [x] W10d T2.8 Android 雲端設定（Keystore 金鑰）＋路由接線＋中翻英走雲端
  - [x] 2026-11-13 經你核准合併進 main（審查修正：Keystore 例外不讓鍵盤當掉、清除未儲存的測試金鑰、密碼欄位、解密移出主執行緒；單元測試 193 項）：設定頁「雲端服務」區塊、Keystore AES-GCM 金鑰保存（備份排除）、啟動載入 `set_cloud_services`、路由 區網 → 雲端 → 本地、來源選單「雲端」、中翻英區網 Qwen → 雲端
  - [ ] 🧑 合併後你自己手機實測（不列入 agent 驗收，見 human-checklist）
- [x] 2026-11-13 Linux 建置與模擬器驗證（工具裝在 `tests/tmp/`，你同意）：`assembleDebug lint testDebugUnitTest` 通過（單元測試 146 項）；APK 的 `.so` 16 KB 對齊；`tools/build-android.sh` 用拋棄式金鑰完整跑通（APK 已刪）；Android 16 模擬器上鍵盤、來源選單、區網 TEA／Breeze、中翻英、本機模型下載與辨識（CER 7.7%）都正常，沒有當機。詳見 `android_handover.md` 第 2 節
  - [x] 修正：TEA `:8001` 也要金鑰，共用預設檔 `needs_key`／`default_keys` 加上 `*-tea-asr`（你決定；桌面套用對話框 TEA 也會出現金鑰欄）
- [x] 2026-11-13 Android 介面精修（你要求）：共用主題 `ui/V2cTheme.kt`（色票、圓角、字級對齊桌面 `apps/desktop/ui/app.css`，淺色／深色）；App 圖示改用桌面的候選 B（adaptive icon）；設定頁改成工具軟體風格（品牌列、進度卡、步驟清單、完成後可直接試打、使用說明）；鍵盤與 debug 比較工具套用同一主題；修正從鍵盤挑選器選 v2c 後第 3 步不會變成已完成、鍵盤彈出時內容被推到狀態列下、深色模式麥克風圖示對比不足。模擬器淺色／深色截圖確認，lint 0 錯誤、單元測試 146 項通過
- [ ] **檢查點 2**：手機使用一週；決定 Linux 用哪台電腦

## Phase 3 — Linux（Ubuntu GNOME Wayland）
> 2026-11-13 你決定：Phase 0～4 的 Linux 實機安裝與驗收不在 Windows 這邊等待，一律交給 `linux_handover.md`，在 Linux 機器上做；下列 Linux 🧑 項目與檢查點 3 視為「已移交」，不擋後續進度。
- [ ] W11 T3.0 重新查證並拆出 T3.1～T3.4 任務卡
  - [x] 2026-11-10：Linux 主機改為目前執行 agent 的電腦（使用者決定）；檢查點 2 **尚未通過**，使用者授權提前進行
  - [x] 唯讀查證本機（Ubuntu 22.04／GNOME 42 Wayland：沒有 GlobalShortcuts、Clipboard portal，RemoteDesktop v1；沒有麥克風、NVIDIA、cmake、webkit2gtk-4.1）與既有 LLM（llama.cpp Qwen3.8-27B，10.20.30.23:8000，不支援音訊），更新 plan.md 第 9 節並拆出 T3.1～T3.4
  - [x] 🧑 核准 T3.0（卡片＋第 9 節）——2026-11-10 核准，`t3-linux-integration` 已併入本機 main（未 push）
- [ ] W12 T3.1 能力偵測＋熱鍵（portal → evdev → 不可用）
  - [x] `linux::caps::{LinuxCaps, probe()}`（唯讀：環境變數、portal Introspect＋`version`、`/proc/bus/input/devices`、試開裝置）；`linux::hotkey::{HotkeyBackend, select_backend(), LinuxHotkey}`；evdev／portal 事件轉換＋mock 測試（自動重複、權限拒絕、後端順序、SYN_DROPPED、接上 `trigger` 跑按住說話／雙擊免持／Ctrl+C／Shift 翻譯／Esc）
  - [x] 本機唯讀實測（`-- --ignored linux_real`）：沒有 GlobalShortcuts、RemoteDesktop v1、沒有 Clipboard；`/dev/input/event0` 為 EACCES；本機**沒有接任何鍵盤裝置**（只有電源鈕／HDMI），後端判定為不可用
  - [ ] 🧑 把使用者加入 `input` 群組（`sudo usermod -aG input $USER`，重新登入）並接上實體鍵盤後實機按鍵
  - [ ] 🧑 在 GNOME ≥ 48 的機器測 GlobalShortcuts（綁定對話框、按住／放開事件）
  - [x] 🧑 核准合併 T3.1（2026-11-10，隨 `t3-linux-integration` 合併到本機 main）
- [ ] W12 T3.3 既有 LLM 串接＋端到端模擬
  - [x] wiremock 測試（由 `Config` 建 provider：`[local]`／`[[cloud]]`；連線被拒、逾時、401、500、501、`finish_reason=length`、壞 JSON、`reasoning_content`、`<think>`；潤飾失敗退回去贅字、翻譯回報錯誤）：`crates/v2c-platform/tests/linux_llm.rs`
  - [x] 遠端相容 ASR（`CompatAsr`）wiremock 測試與兩台遠端服務設定：`crates/v2c-platform/tests/linux_asr.rs`
  - [x] 端到端模擬（熱鍵事件 → 狀態機 → 管線 → 注入計畫 → 記錄用 Injector；mock ASR 與 CompatAsr 兩種）＋日誌不含文字：`crates/v2c-platform/tests/linux_e2e_sim.rs`
  - [x] `docs/linux-setup.md`
  - [x] 真實 LLM（`llm_real`）實測：潤飾直接呼叫成功約 2.5 秒；經管線 1 秒預算逾時並退回；中翻英時好時壞（思考吃掉 max_tokens → `finish_reason=length`）
  - [x] 真實 ASR（`asr_real`，英文合成語音）：結果正確（CER 0），每次約 5.6 秒，預設 `asr_cloud_ms=5000` 每次逾時；真實端到端（`e2e_real`）在逾時調到 15 秒後通過
  - [ ] 中文語音辨識實測（沒有中文合成語音與麥克風）
  - [x] T3.2 合併後接上真正的 `LinuxInjector`（整合分支：`linux_injector_pastes_the_pipeline_output_into_a_simulated_app`，模擬桌面上兩行貼上、Shift+Enter 不送出、按鍵全部放開、原剪貼簿還原）
  - [ ] 🧑 核准「LLM 額外請求欄位」設定提案（見 `docs/linux-setup.md`；main 0.1.3 已內建關閉思考）
- [ ] W13 T3.2 剪貼簿注入（RemoteDesktop＋Clipboard portal）
  - [x] `linux::inject::{LinuxInjector<C, K>, InjectConfig, select_injector(), portal_injector()}`、`linux::clipboard::{ClipboardBackend, PortalClipboard}`、`linux::keys::{KeyBackend, ModifierState, PortalKeys, PortalSession}`；`InjectError::{PermissionDenied, Unsupported}`；`Text`／`Paste` 一律貼上，換行以 keycode 送；mock 測試涵蓋多行、Shift+Enter、修飾鍵逾時、權限拒絕、剪貼簿設定失敗、Ctrl+V 送一半仍放開、還原與被別人改過不還原
  - [x] 本機唯讀實測（`-- --ignored linux_real_select_injector`）：GNOME 42 判定 `Unsupported`（沒有 Clipboard portal、RemoteDesktop 只有 v1）
  - [ ] 修飾鍵狀態：portal 無法讀實體按鍵（`ModifierState::Unknown` → 不等待）；之後可改由 evdev 提供
  - [x] `apps/desktop` 的 `inject_error_code` 補上兩個新變體（a0ee91d）
  - [x] 審查修正：工作階段只在 `prepare` 開啟、執行結束後才丟棄（不會在中途再跳對話框）；中途失敗盡力還原；權限/不支援錯誤保留種類；剪貼簿訊號限定 portal 送出者並忽略過期的擁有者變更
  - [ ] 🧑 在 GNOME ≥ 45 實機測貼上到 gedit／Firefox／終端機；RemoteDesktop 同意對話框按「取消」的提示
  - [x] 🧑 核准合併 T3.2（2026-11-10，隨 `t3-linux-integration` 合併到本機 main）
- [ ] W14 T3.4 通知提示＋打包
  - [x] `linux::notify::{notification_for, Notifier, DbusNotifier}`：狀態（錄音中／辨識中／潤飾中／完成／已複製請按 Ctrl+V／權限不足、不支援剪貼簿、熱鍵無法使用等錯誤）→ 通知內容的純函式，只有固定 UI 字串、不含辨識文字；`Notify` 以 `replaces_id` 更新同一個泡泡，進度狀態加 `transient`；D-Bus 失敗回傳可忽略的錯誤（mock 測試）
  - [x] `tools/build-linux.sh`：`--check` 列出缺少的依賴與 `apt` 指令並以非 0 結束（不自動安裝）；建置 .deb／AppImage → 複製到 `releases/` → 更新 `SHA256SUMS.txt`。本機 `--check` 實測：缺 webkit2gtk-4.1、libsoup-3、gtk3、ayatana-appindicator、librsvg、cmake、clang、libclang，exit 1
  - [ ] 🧑 安裝 Tauri Linux 依賴後執行 `bash tools/build-linux.sh`
  - [ ] 🧑 實機看通知（`cargo test -p v2c-platform -- --ignored linux_real_notify`）
  - [ ] 🧑 核准 `tauri.conf.json` 的 Linux 打包設定與合併 T3.4
- [x] 整合分支 `t3-linux-integration`（2026-11-10，基於 origin/main 0.1.3；T3.1～T3.4 各經獨立審查通過）：`cargo test -p v2c-core -p v2c-platform` 全部通過、clippy／fmt 通過；真實 LLM（8000）4/4、真實 ASR（8002，英文合成句）在預設 5 秒逾時下失敗、放寬到 15 秒通過（約 5.6 秒，CER 0）；**不代表真實 GNOME Wayland 端到端可用**
- [ ] W15 T3.5 IBus 引擎（熱鍵＋CommitText 輸出）
  - [x] `linux::ibus::{IbusAddress, IbusEngine, IbusHotkey, IbusInjector, Registration, ComponentDesc, EngineDesc, v2c_component()}`、`PlatformError::Ibus`；位址依 ibus 1.5.26 `ibusshare.c`（`IBUS_ADDRESS` → `IBUS_ADDRESS_FILE` → `~/.config/ibus/bus/<machine-id>-unix-<WAYLAND_DISPLAY>`，並檢查 daemon pid）；Factory／Engine／Service D-Bus 物件（zbus 5.19），右 Ctrl 吞掉、其他鍵放行、自動重複丟棄；`Text`／`Paste` → `CommitText`，`NewLine` → `ForwardKeyEvent(Return, 28)` 按下＋放開（ShiftEnter 帶 Shift）
  - [x] `tools/ibus/v2c.xml`（exec `/usr/bin/v2c --ibus`，T3.7 安裝到 `/usr/share/ibus/component/`）；單元測試檢查與 `v2c_component()` 一致
  - [x] mock 測試：轉換表、序列進真正的 `trigger::Trigger`（按住說話、雙擊免持、Ctrl+C 取消、Shift 翻譯、Esc）、一般按鍵放行、`IBusText` 位元組、注入動作序列、沒焦點時報錯不送出、錯誤／Debug 不含文字
  - [x] 本機真實（`-- --ignored ibus_real --test-threads=1`）：在**私人** ibus-daemon（同一個 1.5.26 執行檔，獨立 socket，不連 session bus）上動態註冊 `v2c-test`、測試客戶端 `CreateInputContext` → `FocusIn` → `SetEngine`、右 Ctrl 按住 0.5 秒 → `StartRecording` + `StopAndProcess`、`a` 放行、收到兩筆中文 `CommitText` 與四個 `ForwardKeyEvent`、關閉後引擎消失；使用者的 daemon 只做唯讀查詢。沒在使用者 daemon 上註冊的原因：1.5.26 的動態元件消失時 `bus_ibus_impl_check_global_engine` 可能把焦點輸入框的引擎設成 NULL
  - [x] 發現：IBus 全域引擎模式下，輸入框失焦後引擎會被移到內部 fake context 並再次收到 FocusIn／Enable；因此只有「FocusIn 後收到過按鍵」的引擎才是輸出目標，否則 `IbusInjector` 回報錯誤（不會打到別處）
  - [x] 審查修正：sink 不在鎖內呼叫（sink 內呼叫 `stop()` 不會卡住 `ProcessKeyEvent`，有測試）；`IbusEngine::is_connected()`／`on_disconnect()`（私人 daemon 被關掉時實測觸發，`close()` 不觸發）；註明 zbus 5.19 `Message::header()` 遇到具名寄件者會 panic、引擎連線為何不受影響；`NO_FOCUSED_INPUT` 時呼叫端必須保留文字（T3.6 做紀錄／剪貼簿＋通知）
  - [ ] `Registration::Launched`（由 ibus-daemon 依 component XML 啟動、RequestName）尚未實測（要先安裝 XML）
  - [ ] 🧑 在 GNOME 設定加入 v2c 輸入來源，在 gedit／Firefox／終端機實機按住右 Ctrl 說話（含：吞掉右 Ctrl 後右 Ctrl+C 是否仍是複製、ForwardKeyEvent 的 Enter／Shift+Enter 在各 App 的效果）
  - [x] 🧑 核准合併 T3.5（2026-11-11，本機合併到 main，未 push）
- [ ] W16 T3.6 桌面 App 支援 Linux
  - [x] A 部分（不需 Tauri 依賴）：`linux::secret::install_default_store()` 以 `zbus-secret-service-keyring-store` 1.0.1（`crypto-rust`，純 Rust zbus、不需 libdbus；相容 keyring-core 1.0.1）安裝 Secret Service 為 keyring-core 預設 store；`linux::secret::probe()` 唯讀狀態；`linux::protect::SecretServiceProtector`：AES-256-GCM（ring 0.17，Cargo.lock 已有）、隨機 96-bit nonce、格式 `[01][nonce][密文+tag]`，256-bit 金鑰首次使用時產生並存進 Secret Service（service `v2c-history`／user `history-key`），絕不覆寫既有金鑰：只有在「沒有項目」、政策為 `CreateIfMissing`、且解鎖預設 collection 後再查仍找不到時才產生，寫入後重讀並採用存下的值（多個行程同時首次使用會收斂）；紀錄庫已有資料時桌面版用 `MustExist`；金鑰與解密緩衝以 zeroize 清除；取金鑰失敗後 10 秒內快速失敗（避免重複跳解鎖視窗）；`KeySource` trait＋記憶體金鑰的 mock 測試（往返、竄改、錯金鑰、版本位元組、空輸入、nonce 不重複、Debug／錯誤不含明文或金鑰）
  - [x] 本機唯讀實測 `-- --ignored secret_real`：Secret Service 在 session bus 上，`login`（預設、未鎖定）與 `session` 兩個 collection；寫入測試需另設 `V2C_SECRET_REAL_WRITE=1`，**未執行**
  - [x] B 部分（2026-11-10，分支 `t3.6b-linux-desktop`）：建置套件裝好後 `cargo build/test -p v2c-desktop` 在 Linux 通過（先前寫好的 Linux `cfg` 分支不用改就能編譯）；`cargo build/test/clippy --workspace`、`fmt --check` 全部通過（whisper-rs CPU 版，`sensevoice` feature 照常編譯，sherpa-onnx 的 `.so` 已在 target 內）
  - [x] IBus 接線（`apps/desktop/src-tauri/src/linux_app/`）：IBus 引擎為主要熱鍵＋注入，連不上或 `V2C_IBUS=off` 時退回 T3.1 portal／evdev 熱鍵與 T3.2 portal 注入；IBus 注入沒打出字時改走 portal（有的話）；元件 XML 已安裝 → `Registration::Launched`，沒安裝 → 不碰 IBus（`Dynamic` 只在 `V2C_IBUS=dynamic` 時，避免 1.5.26 拔掉全域引擎）；`on_disconnect` → 通知「輸入法連線中斷」＋背景重新連線（1/2/5/10/30 秒），啟動時連不上也會在背景重試，連上後停掉備援熱鍵（不會重複收鍵）
  - [x] `v2c --ibus`：以背景模式啟動（不開主視窗）並以元件名稱連上；v2c 已在執行時由單一執行個體外掛交給既有行程（只重新連 IBus、不開視窗），新行程立刻結束——實測（私人 D-Bus＋Xvfb）第二個行程 45 ms 結束、第一個行程收到並立即重試
  - [x] 文字保留：注入失敗時寫進加密紀錄；紀錄關閉／金鑰庫不可用時保留在記憶體（最多 20 筆，不落地），列在「輸入紀錄」頁最上方（負數 id）；通知「文字沒有輸入」；新狀態碼 `inject_no_input`、`ime_disconnected`；日誌只記字數（有日誌測試）
  - [x] Wayland：狀態事件 → `DbusNotifier`（一次說話一則通知原地更新；潤飾退回等提示不跳通知）；通知在獨立執行緒，Secret Service 連線也移到背景執行緒（實測：沒有 keyring daemon 時啟動原本會卡 25 秒等 D-Bus 啟動）
  - [x] 修正：Linux X11 下浮動標籤在建立時呼叫 `set_ignore_cursor_events` 會讓 tao `unwrap()` 而整個程式中止（實測），改成每次顯示後再設定；`build.rs` 在 Linux 加 rpath `$ORIGIN:$ORIGIN/../lib/v2c`（否則 `target/debug/v2c` 找不到 `libsherpa-onnx-c-api.so`）
  - [x] Linux 預設 `[gpu] enabled = false`；路徑：`~/.config/v2c/`（設定、紀錄、日誌、詞庫）、`~/.local/share/v2c/models/`（寫進 `docs/linux-setup.md` 第 6 節）
  - [x] 實際啟動（私人 D-Bus、不允許服務啟動、Xvfb、暫存 HOME、`V2C_IBUS=off`／`launched`）：X11 與 Wayland 兩種工作階段都能啟動並跑到 controller、fallback 熱鍵回報 `hotkey_failed`、沒有麥克風回報 `mic_config_failed`，無 panic；沒有碰使用者的 ibus-daemon、輸入來源、鑰匙圈、通知
  - [ ] 🧑 Windows 上重新建置與測試，確認沒有回歸（共用檔案的改動見 T3.6 報告）
  - [ ] 🧑 安裝 `tools/ibus/v2c.xml` 後實測 `Registration::Launched`、`v2c --ibus` 由 ibus-daemon 啟動、`ibus restart` 後自動重新連線
  - [x] 🧑 核准合併 T3.6（2026-11-11，本機合併到 main，未 push）
  - [ ] 🧑 實機寫入測試：`V2C_SECRET_REAL_WRITE=1 cargo test -p v2c-platform -- --ignored secret_real_write`（會在登入鑰匙圈建立再刪除一個 `v2c-test` 項目）
- [ ] W17 T3.7 .deb／AppImage 交付到 `releases/`
  - [x] `apps/desktop/src-tauri/tauri.linux.conf.json`（只在 Linux 合併，Windows 的 NSIS 設定不變）：deb＋AppImage；.deb 裝 `/usr/bin/v2c`、`/usr/share/ibus/component/v2c.xml`、`/usr/lib/v2c/libsherpa-onnx-c-api.so`／`libonnxruntime.so`（rpath `$ORIGIN/../lib/v2c`）、`/usr/lib/v2c/docs/`；相依 ibus、libasound2｜libasound2t64、libdbus-1-3（Tauri 自動加 webkit2gtk、gtk3、ayatana-appindicator）；建議 gnome-keyring
  - [x] `tools/build-linux.sh --stage-libs`（`beforeBundleCommand`）把 sherpa-onnx `.so` 從 target 複製到 git-ignored 的 `runtime-dlls/`
  - [x] `bash tools/build-linux.sh` 成功：`releases/v2c_0.1.3_amd64.deb`、`v2c_0.1.3_amd64.AppImage` 與 `SHA256SUMS.txt`；`dpkg-deb -I`／`-c` 內容正確，解開後 `ldd` 找得到 sherpa／onnx 函式庫；AppImage `--appimage-extract` 檢查（linuxdeploy 把 rpath 改成 `$ORIGIN/../lib`，函式庫在 `usr/lib/`）
  - [x] `docs/linux-setup.md` 第 7 節（安裝、輸入來源、兩個遠端服務、AppImage 限制）、README Linux 段落
  - [ ] 🧑 `sudo apt install ./releases/v2c_0.1.3_amd64.deb`、`ibus restart`、加入 v2c 輸入來源、實機說話（含 `v2c --ibus` 由 ibus-daemon 啟動）
  - [x] 🧑 核准合併 T3.7（2026-11-11，本機合併到 main，未 push）
- [x] W17b T3.8 同步 Windows 0.1.4 到 Linux（2026-11-11）
  - [x] 合併 `origin/main` 0.1.4（T1.12 TEA-ASR 本機引擎、T1.13 端點名稱、T1.14 設定儲存／即時狀態／地端測試）；無文字衝突，`linux_e2e_sim` 補上 `CloudService.name`
  - [x] 沒有 CUDA 的版本（Linux 安裝包、開發版）在「地端語音模型」不提供 TEA-ASR-1.1 下載，改提示用遠端服務；Windows CUDA 正式版畫面不變（獨立審查：Windows 執行、介面、建置、安裝檔都不受影響）
  - [x] `crates/v2c-platform/tests/linux_*.rs` 加 `#![cfg(target_os = "linux")]`，Windows 上 `cargo test --workspace` 不會編譯 Linux 測試
  - [x] `releases/v2c_0.1.4_amd64.deb`、`v2c_0.1.4_amd64.AppImage`
  - [ ] 🧑 Windows 上 `cargo test --workspace` 與 `npm run tauri:build:cuda` 確認沒有回歸（這台 Linux 無法建置 Windows）
- [x] **檢查點 3**：第一版交付（2026-11-13 已移交 `linux_handover.md`；實機結果由 Linux 端回報）
  - [x] 2026-11-11：Linux 語音辨識定案為遠端 `tea-asr-1`＋本機 SenseVoice 備援（`docs/linux-setup.md` 第 3、4 節）
  - [x] 2026-11-11：IBus 限制「輸入來源不是 v2c 時右 Ctrl 沒反應」決定保留並寫進文件（第 6.3 節）
  - [ ] 🧑 實機安裝 .deb、按住說話成功後才算通過（只有模擬測試通過，不算實機交付）

## Phase 4 — 介面精簡、預設組態檔、新圖示（0.2.0，2026-11-12）
> 計畫：`tasks/plan.md` 第 13 節；Linux 交接：`linux_handover.md`。規格直接寫在 agent 指示裡（沒有 `cards/T4.*.md`）；每張都經 Opus 獨立審查後合併到本機 main。
- [x] W18 T4.0 設計 token＋共用元件＋4 項導覽（舊網址轉址）＋dev-mock＋`npm run check`／`npm test`
- [x] W18 T4.1 預設組態檔 TN／RD＋`presets_*` 指令＋套用對話框（審查修正：不覆蓋非自己的服務、端點一改就刪舊金鑰、能力驗證、拒絕網路路徑）
- [x] W18 T4.5 圖示候選；你選定方案 B（對話氣泡＋麥克風＋黃色 V），系統列淺／深兩版
- [x] W19 T4.2 首頁（狀態卡、目前使用中、預設組態卡、常用設定立即儲存）
- [x] W19 T4.3 設定頁（常用 4 項＋收合的「進階」、底部「重新執行初次設定」；儲存行為不變）
- [x] W19 T4.4 服務頁依 TN／RD／其他分組；詞庫與紀錄、初次設定、浮動標籤換新樣式
- [x] W20 T4.6a 套用圖示 B、系統列依工作列主題切換（Windows 每 3 秒讀登錄）、導覽列標誌、版本 0.2.0
- [x] W20 T4.6b `docs/`、README 改寫
- [x] W20 T4.7 浮動標籤：錄音＝黑底綠色心電圖波形、辨識／潤飾＝進度條、不顯示狀態文字、完成 250 ms 淡出；免持右側「按右 Ctrl 結束」
- [x] T4.8 TN／RD 預設組態內建 Breeze-ASR 共用預設金鑰 `tn8227`（你決定進 git）；套用順序：輸入的 → 已存且端點未變的 → 預設；預設金鑰寫入失敗只略過並提示，不會讓套用失敗
- [x] main 上 `cargo test --workspace`、clippy、fmt、`npm run check`／`test`／`build` 全部通過
- [x] Windows 安裝檔 `releases/v2c_0.2.0_x64-setup.exe`（2026-11-12 重建，含 T4.8；CUDA 版，458.1 MiB，SHA-256 `4eb66fd4…eda162c`，建置機 Defender 掃描無威脅）
- [ ] 🧑 檢查點 4（Windows）：改用 **0.3.0** 驗收（2026-11-13 你決定）：安裝 0.3.0，TN、RD 各套用一次並實際說話；確認介面夠簡潔、浮動標籤順暢（見 human-checklist）
  - [x] 2026-11-13 修正：0.3.0 第一次建置（18:14）套用預設組態／從檔案載入時預覽畫面當掉、整個視窗無法操作（`props_invalid_value`，已由 `f953eff` 修正）；另外讓對話框內的畫面錯誤只顯示錯誤並可關閉，不再鎖住整個視窗。Edge 實測 TN、RD、取消／Esc、從預設對話框載入檔案、設定頁匯入皆通過，舊版可重現當機
- [x] Linux：`linux_handover.md` 第 3 節建置與測試通過（2026-11-12，Ubuntu 22.04）
- [x] W21 T4.9 Wayland 通知比照 0.2.0 浮動標籤精簡：正常說話不跳通知，只在出錯、文字沒輸入時通知；免持開始跳「按右 Ctrl 結束」（`linux_app/notes.rs`、`v2c-platform` `NotifyStatus::HandsFree`）
- [x] Linux 實機驗收：已移交 `linux_handover.md` 第 4.2～4.5 節（2026-11-13 你決定，不在 Windows 這邊等待）
- [x] 2026-11-14 介面再精簡（你決定，功能不刪只搬）：首頁只留狀態與預設組態；「目前使用中」移到服務頁頂端；設定頁主畫面只留麥克風與一般，其餘收進「進階」，熱鍵時間／顯示卡記憶體／麥克風模式／雲端再收進「進階 → 專家」；版本行移到設定頁底部
  - [ ] 🧑 實機看一眼：首頁、服務頁、設定頁的「進階」「專家」展開與未儲存標示

- [x] 2026-11-14 浮動標籤改金黃色（你選定：A 液面圓球＋C 完成發光）：錄音波形由左往右流動、不受 Windows「動畫效果」關閉影響；處理中改為填滿的金色圓球，取代進度條；`DONE_MS` 250 → 550 ms
  - [ ] 🧑 實機看一眼（按住右 Ctrl 說話、雙擊免持、Shift＋右 Ctrl 中翻英）

## Phase 5 — 組態檔匯出／匯入（2026-11-13）
> 計畫：`tasks/plan.md` 第 14 節；`v2cplan.md` 第 2 節。金鑰不匯出；範圍＝服務＋用途＋詞庫；匯入＝合併並先預覽。
- [x] W22 T5.1 core `portable`（解析、驗證、合併計畫、匯出）＋`docs/config-file.md` 手寫規則＋範例檔（2026-11-13 經你核准合併；審查後介面：`plan_merge(..., has_key)`、`export -> Exported`、錯誤碼沿用 presets.rs、未知欄位列在預覽、檔案上限 256 KB；`portable::` 25 個測試、fixture 在 `tests/fixtures/config/`）
- [x] W23 T5.2 桌面匯出／匯入（Windows＋Linux 同一份 Tauri 程式；2026-11-13 經你核准合併）：`commands/config_io.rs`（`config_export`／`config_import_preview`／`config_import_apply`＋兩個檔案對話框指令）、設定頁「匯出與匯入設定」、`ConfigImportDialog`、`docs/cloud-setup.md` 新增一節；桌面測試 231 個（新增 18）
- [ ] 🧑 T5.2 實機驗收（Windows 安裝版、Linux GNOME Wayland，見 human-checklist）
- [x] W23 T5.3 FFI＋Android 匯出／匯入（需 T2.8）（2026-11-13 經你核准合併：FFI 新增 `parse_config_file`、`export_config_file`；`v2c-ffi` 49 個測試、Kotlin `ConfigFileIoTest` 15 個；🧑 實機驗收見 human-checklist）
- [ ] 🧑 T5.3 實機驗收（Windows 匯出 → 手機匯入、手機匯出 → Windows 匯入，見 human-checklist）

## 桌面加速（2026-11-13）
> 基準：啟動到可說話約 7.4 秒；放開到出字 1.7～2.3 秒。你決定：不改輸出、不改 `v2c-core` 公開介面（不做 q5_0、短句跳過潤飾、串流輸出、effort、prewarm）。
- [x] W24 T4.10 辨識與啟動（audio_ctx 依錄音長度、提早載入、暖機、浮動標籤延後、Xrun 計數）
  - 2026-11-13 經你核准合併：辨識（bench，GPU 空閒）1939 → 1311 ms（−32%），錯字率 3.6% → 3.3%；啟動到可說話 4.88 → 2.72 秒（背景暖機；量測見 `tasks/spike-results.md`）。審查修正：早期狀態事件不漏、單一實例檢查後才載入、暖機後才量顯示卡記憶體
  - [ ] 🧑 日常使用一天，看日誌 `Timings latency_ms` 與 `xruns`
- [x] W24 T4.11 潤飾連線重用＋Claude 提示詞快取

## 0.3.0 交付（2026-11-13）
> 你決定：Windows、Linux、Android 一起用 0.3.0（含 T2.7、T2.8、T4.10、T4.11、T5.1～T5.3）。
- [x] 版本號 0.3.0（`Cargo.toml`、`tauri.conf.json`、`package.json`、`tools/ibus/v2c.xml`、Android `versionName` 0.3.0／`versionCode` 3）
- [x] Windows 安裝檔 `releases/v2c_0.3.0_x64-setup.exe`（2026-11-14 09:44 重建，main `40584b6`：含介面再精簡 ui-slim、浮動標籤金色波形＋紫色圓點＋填滿圓球 overlay-gold，以及先前的對話框修正與 origin 的「套用不再詢問區網」「立即使用已存金鑰」；CUDA 版，458.2 MiB，SHA-256 `2c4f9d01…8fc10e03b`，建置機 Defender 掃描無威脅；取代 00:05 的 `e3c4412b…`）
- [x] Linux：照新版 `linux_handover.md` 用目前的 main 重新打包 0.3.0 .deb／AppImage（2026-11-14，結果見「0.3.0 交付」）
- [x] Android APK `releases/v2c_0.3.0_android.apk`（versionCode 3，55 MiB，SHA-256 `c1967708…74c1351b`，與 0.1.0／0.2.0 同一把簽署金鑰，可覆蓋安裝；16 KB 對齊通過）
- [x] `docs/`、README 改寫為 0.3.0，並經獨立 agent 對照程式與介面文字核對
- [x] `linux_handover.md` 改寫為 0.3.0（含給 Linux agent 的提示詞）
- [x] Linux：照 `linux_handover.md` 建置 .deb／AppImage 0.3.0 並驗證（2026-11-13，Ubuntu 22.04／GNOME 42 Wayland）
  - [x] 第 3 節全部 exit 0：`cargo test --workspace` 858 通過／0 失敗／21 忽略；clippy 0 警告（Linux cfg 分支 `EarlyStatus`、`notes_rx` 編譯無誤，不需 t4.10b）；fmt；`npm ci`／`check`（202 檔 0／0）／`test`（49）／`build`；`build-linux.sh --check`／建置
  - [x] `releases/linux/v2c_0.3.0_amd64.deb`（含 T4.12b，SHA-256 `5c8ef183…fdcea0e`）、`v2c_0.3.0_amd64.AppImage`（`6b544b87…6cff157`），`SHA256SUMS.txt` 已更新；0.2.0 安裝檔由腳本移除
  - [x] 啟動到 `speech recognition ready`（3 次中位數）：0.2.0 .deb 1394 ms；0.3.0 執行檔 1415 ms、AppImage 1442 ms。Linux 主要花在 SenseVoice 載入（約 1.3 秒），T4.10 的加速針對 Breeze（GPU），Linux 沒有變快也沒有變慢
  - [x] 重複開啟：執行中再開一般啟動與 `--ibus` 都立即結束（顯示既有視窗／IBus 重新連線），沒有第二組 `local ASR selected`
  - [x] 日誌與 `config.toml` 沒有內建金鑰（0 筆）、沒有中文字（0 行）；`Timings` 只有數字欄位（0.3.0 的 `xruns=` 要實際說話才會出現，列入 human-checklist）
  - [x] T4.12b：0.3.0 仍有 Linux 金鑰庫啟動時序問題（啟動時所有雲端服務 `no credential store`、整個工作階段默默改用地端）。修正：Secret Service 接上後 `Engine::rebuild_providers()` 依目前設定重建（期間設定變了就用新設定再建）。套到 0.3.0（與 T4.10 `EarlyStatus` 衝突，兩邊保留），全部指令通過（859 項），獨立審查通過，2026-11-13 經你核准合併；AppImage 實測鑰匙圈接上後 2 ms 重建。審查備註：啟動約 25 秒內剛好在鑰匙圈接上那一刻儲存服務設定，仍可能沒帶到金鑰（下次改設定即恢復），不擋合併
- [x] 修正「套用預設組態」「匯入設定」沒反應或顯示成功但沒生效（2026-11-13 經你核准合併，008bf57／9ab0dce／c99d4a1）
  - [x] 原因 1：f953eff 之前的版本預覽畫面會當掉（`keys[id]` 未定義，Svelte 5 `props_invalid_value`），第 2 步不會出現；稍早的 Linux 安裝檔與 Windows 0.3.0 安裝檔都在這之前建置
  - [x] 原因 2：雲端服務只在建立時讀金鑰，`config.toml` 沒變時重新載入直接略過，只改金鑰（重套同一組預設、匯入沒變的檔、服務頁存金鑰）要重開才生效。修正：`announce_saved` 存完一律 `rebuild_providers()`；新增測試
  - [x] 套用不再先詢問區網 `/v1/models`（每個端點最多 1 秒），直接用檔案裡的 `llm_model`；`v2cplan.md` 第 2 節記下這個決定
  - [x] 全部檢查通過（861 項測試、clippy、fmt、npm test／check），兩位獨立審查都通過
  - [x] 重建 Linux：`v2c_0.3.0_amd64.deb` SHA-256 `f96500a6…a3da79`、`v2c_0.3.0_amd64.AppImage` `735544bd…dd0444b`
  - [x] AppImage 實測：套用 TN（TEA）25 ms 生效、匯入 RD 範例檔（Breeze）15 ms 生效，六個 TN／RD 服務測試連線全過
  - [x] .deb 由你安裝後冒煙測試：套用 TN（TEA）17 ms、RD（Breeze）18 ms 都顯示「設定立即生效」並立即重建服務；六個服務測試連線全過；日誌 0 ERROR、0 金鑰、0 中文；設定已還原
  - [ ] 🧑 Windows：拉最新 main 重建安裝檔，測同樣兩個流程（見 human-checklist「0.3.0 修正」）
- [x] 2026-11-14 Linux 重新打包（main `b715341`，含 ui-slim、overlay-gold、對話框修正；照 `linux_handover.md`）
  - [x] 第 3 節全部 exit 0：`cargo test --workspace` 861 通過／0 失敗／21 忽略（比交接預期 858 多的 3 項是 11-13 修正新增的測試）；clippy、fmt；`npm ci`／`check`（204 檔 0／0）／`test`（57）／`build`；`build-linux.sh --check`／建置。沒有 Linux 專屬失敗，不需修正分支
  - [x] `releases/linux/v2c_0.3.0_amd64.deb` 22.0 MiB，SHA-256 `7651095d…5e55904e`；`v2c_0.3.0_amd64.AppImage` 96.3 MiB，`8cbffec2…5e4d66db`；`SHA256SUMS.txt` 已更新並核對通過
  - [x] 你安裝 .deb 後（`/usr/bin/v2c` 與 .deb 內容一致，`dpkg --audit` 無問題）啟動：版本 0.3.0；Secret Service 接上後 1 ms 重建雲端服務；IBus 引擎已註冊；SenseVoice 就緒（安裝後第一次啟動 `load_ms=2353`，上一輪約 1.3 秒，可能是剛安裝、檔案還沒進快取）
  - [x] 本次 24 行日誌：0 ERROR、0 金鑰、0 中文；詞庫只記筆數；`config.toml` 沒有金鑰、未被改動
  - [ ] 🧑 第 4.1 節介面目視、4.2 節 X11 浮動標籤（選做）、4.3 節說話輸入：見 human-checklist「Linux 0.3.0 重新打包」
- [ ] 🧑 安裝 0.3.0（Windows、Android、Linux）實機驗收：見 `tasks/human-checklist.md` Phase 5 與 T4.10 項目
## Android 鍵盤與 App 介面極簡化（2026-11-14，分支 `t2.x-android-slim`）
> 計畫：金色錄音動畫與 Windows 0.3.0 一致、刪減鍵盤窗格與設定頁；功能不變，只改排版、圖示、動畫，加一個「鍵盤來源」勾選設定。
- [x] 動畫邏輯移植成純 Kotlin（`ui/overlay/GoldWave.kt`，對照桌面 `wave.js`）＋單元測試 `GoldWaveTest`（對照 `overlay-wave.test.js`）
- [x] 繪圖元件：`keyboard/GoldTrace.kt`（金色心電圖、左側紫點、右側淡出）、`keyboard/GoldOrb.kt`（金色液體圓球、白熱、發光）、`keyboard/RecordButton.kt`（紫點＋金圈、錄音呼吸、停止方塊；辨識中換成圓球）、`keyboard/GoldClock.kt`（只在錄音時逐幀）
- [x] `KeyboardView.kt` 重排：紫金柔光底色（亮／暗 token 在 `V2cTheme.kt`）、來源標籤 ▾（點一下或長按開選單）＋齒輪、翻譯鍵圖示＋燈號、右欄 ⌫／␣／↵ 圖示鍵、待命不顯示提示、移除舊長條波形
- [x] 空白鍵：`EditorKeys.space()` 點一下輸入一個空白＋測試
- [x] 鍵盤來源勾選：`SourceMenuState.visibleItems`／`toggleEnabled`／`fallbackPick`／`setEnabled`、`SourcePrefs.enabledPicks`（鍵 `enabled`，預設全部）＋ `SourceMenuTest` 擴充；鍵盤開啟時重讀
- [x] 齒輪 → `SetupActivity`（extra `v2c.section=keyboard`，含 `onNewIntent`）捲到「鍵盤來源」
- [x] 設定頁：三步完成後收成「✓ 已可使用」（可展開）；主畫面只留 鍵盤來源、雲端服務、試用；「怎麼用」與匯入／匯出移到「更多」
- [x] 文件：`v2cplan.md`、`tasks/plan.md` 第 8 節、`docs/android-install.md`
- [x] 獨立審查 agent 審 diff：APPROVE；兩個小問題已修（只勾雲端後刪掉雲端，「自動」保持勾選；齒輪加 `FLAG_ACTIVITY_CLEAR_TOP`，App 在背景也會捲到）＋測試，共 249 項單元測試、lint 0 錯誤
- [x] 🧑 實機試用（2026-11-14，Samsung SM-S9180 安裝 debug APK `releases/v2c_android-slim_debug.apk`）：你確認「看起來沒有問題」，核准合併；細項仍可對照 `tasks/human-checklist.md`「Android 鍵盤極簡化」

## Android 潤飾＋「各用途由誰處理」（2026-11-15，分支 `t2.x-android-routes`）
> 計畫：`~/.claude/plans/android-routes-polish.md`（你 2026-11-15 核准）。手機加入潤飾（預設關），App 分「設定」「服務」兩個分頁，用途改在「各用途由誰處理」指定，鍵盤來源標籤＝App 語音辨識下拉選單。
- [x] FFI（`crates/v2c-ffi`，不改 `v2c-core` 公開介面）：`polish(text, service_id)`（核心潤飾提示詞、空詞庫，逾時同桌面 `scaled_polish_timeout_ms`：3000 ms 起、上限 8000 ms）、`strip_fillers(text)`、`CloudUse::Polish`（`test_connection` 支援）；`export_config_file` 加 `polish_id`、`ConfigFilePreview` 加 `polish_service`；新測試
- [x] 路由 `RoutePrefs`（`v2c_routes`：`asr_cloud`、`polish_on`、`polish`、`polish_cloud`、`translate`、`translate_cloud`）＋純邏輯 `RouteLogic`（解析、遷移、新增服務自動設為備援、移除服務時清理、語音辨識下拉＝鍵盤標籤、卡片摘要、匯入）＋單元測試
- [x] 遷移：第一次啟動由舊版 `uses` 推出各用途的雲端服務，中翻英設「自動」，行為不變；服務不再存 `uses`，送進 FFI 的是服務能做的全部用途
- [x] 潤飾：辨識後（語音輸入鍵）FFI 潤飾 → 失敗／逾時／沒有服務時規則式去贅字＋`to_zh_tw`；中翻英不經潤飾；日誌只記長度、毫秒、服務種類、錯誤碼
- [x] 中翻英依路由：自動／只用區網 Qwen／指定雲端（公司網路內也用）；不可用時說明原因；翻譯鍵燈號依路由
- [x] App 兩個分頁：設定（已可使用、一般＝潤飾開關、各用途由誰處理、鍵盤來源、試用、更多）；服務（目前使用中＝即時、雲端服務卡片拿掉「用於」勾選框，摘要由路由推導，新增服務的一行提示）
- [x] 組態檔：手機匯入套用 `route.polish` 與各用途的雲端服務、匯出寫出 `polish`
- [x] 文件：`v2cplan.md`、`tasks/plan.md` 第 8（新增 8.4）與 14 節、`docs/android-install.md`、`docs/config-file.md`、`crates/v2c-ffi/ANDROID.md`
- [x] 驗證：`cargo test --workspace`、clippy、fmt；Android `assembleDebug lint testDebugUnitTest --rerun-tasks`（282 項單元測試，原 249 項）
- [x] 獨立審查（只給 diff＋計畫）
- [x] 🧑 合併前核准：`v2c-ffi` 介面變更（`polish`、`strip_fillers`、`CloudUse::Polish`、`export_config_file` 多 `polish_id`、`ConfigFilePreview.polish_service`）
- [x] 🧑 實機試用：見 `tasks/human-checklist.md`「Android 潤飾與各用途由誰處理」（2026-11-15 使用者回報測試沒問題，已合併）

## Google Gemini 相容性＋模型選擇（2026-11-15，分支 `t1.x-gemini-compat`，基於 `t2.x-android-routes`）
> 起因：自訂相容端點接 Gemini 一律 HTTP 400（`chat_template_kwargs`）；Gemini 3 Flash 預設思考，回空白或超時；建議模型 `gemini-3.6-flash` 實測 18～25 秒。
- [x] `v2c-core`（不改公開介面）：`OpenAiCompatLlm` 依網址決定關思考的欄位（區網／自架送 `chat_template_kwargs`，`generativelanguage.googleapis.com` 送 `reasoning_effort: "minimal"`，官方雲端不送）；400 時去掉該欄位重送一次，成功就記住；原生 Gemini（文字與語音辨識）送 `thinkingLevel: "minimal"`，同樣 400 時去掉重送並記住
- [x] 建議模型分用途：Gemini 辨識與文字都建議 `gemini-3.5-flash-lite`（使用者選 3.5 系列；OpenAI、Claude 原本就分開）；核心、桌面、Android `CloudKind`、範例設定檔與文件同步；已存的模型名稱不改
- [x] 模型清單：核心濾掉 v2c 用不到的 Gemini／OpenAI 模型；桌面精靈兩個欄位各自的下拉清單（`cloud_models` 多 `asr_models`／`llm_models`）；Android 測試連線通過後讀清單，模型欄位右側「選擇」選單（FFI 新增 `cloud_models` 與 `CloudModelChoices`）
- [x] 桌面精靈：填 Gemini 相容網址時不再提示「網址通常以 /v1 結尾」，改顯示 Gemini 說明
- [x] 文件：`docs/cloud-models.md` Gemini 段、`docs/cloud-setup.md`〈Google Gemini 的設定和其他家不一樣〉（內建服務、自訂端點、語音辨識與 TTS 的差別、免費方案）、`tasks/plan.md` 第 6.2 與 8.3 節、`crates/v2c-ffi/ANDROID.md`
- [x] 驗證：`cargo test --workspace`、clippy、fmt；桌面 `npm test`、`npm run check`；Android `assembleDebug lint testDebugUnitTest`（284 項單元測試）
- [x] 獨立審查（只給 diff）
- [x] 🧑 合併前核准：`v2c-ffi` 介面變更（新增 `cloud_models(service_id)`、`CloudModelChoices`）
- [x] 🧑 實機試用：桌面精靈與手機設定頁用 Gemini 金鑰測試連線、從清單選模型、說幾句話（2026-11-15 使用者回報測試沒問題，已合併）

## 遠端改用 vLLM（2026-11-24）
> 遠端文字模型從 llama.cpp 改成 vLLM 0.31.0（`Qwen3.8-27B-FP8`，舊名 `Qwen3.8-27B-UD-Q6_K_L` 只剩別名）；TEA 改名 `tea-asr-1.1`。
- [x] Linux 冒煙測試（改版前的 v2c-core 完整流程，TN／RD 實際伺服器，共 15 分半）：378 次 0 錯誤、0 次退回基本整理、翻譯 0 殘留中文；潤飾 p50 約 380 ms（最慢 448 ms），翻譯 p50 約 336 ms；五個服務測試連線全過。v2c 原有程式不用改
- [x] 你決定：模型名稱改成連上 API 後自動偵測。`open_ai_compat` 的 `asr_model`／`llm_model = "auto"`（`v2c-core` 新增 `auto_model`、`OpenAiCompatLlm::with_model_detection`）；內建 TN／RD 預設組態與 `docs/examples/` 改用 `"auto"`；介面顯示「自動偵測」。874 項測試、clippy、fmt、npm test 59／check 0／0 通過；實際伺服器 217 次全 `"auto"` 流程 0 錯誤；獨立審查兩輪後通過，經你核准合併（`93250b6`）
- [x] `windows_handover.md`：Windows 重建與驗證步驟、給 Windows agent 的提示詞
- [x] 🧑 Windows：拉 main 重建安裝檔，照 `windows_handover.md` 第 5 節驗證（2026-11-24，CPU 版；GPU 版另外在有顯示卡的電腦建）
  - 2026-11-24 Windows 第一次嘗試（`44c8e8a`）：`v2c-core` 254、`v2c-ffi` 49、`v2c-platform` 51 項通過（2 項忽略），這三個 crate 的 clippy `-D warnings` 和 `cargo fmt --check` 乾淨。`v2c-asr-local`／`v2c-cli`／`v2c-desktop` 與安裝檔沒建：這台缺 LLVM（libclang），也沒有 NVIDIA 顯示卡和 CUDA（只能建 CPU 版）。`npm run check`／`npm test`／`npm run build` 失敗：Node.js 20.17.0 低於 vite 8／rolldown 要求的 `^20.19.0 || >=22.12.0`，npm 略過了 `@rolldown/binding-win32-x64-msvc`。見 human-checklist「Windows 建置環境」
  - [x] 2026-11-24 裝好 Node.js 26.13.1 LTS 與 LLVM 23.1.6 後重跑（`44c8e8a`）：`cargo test --workspace` 712 項通過、0 失敗、5 項忽略（比 Linux 的 874 項少，是 Linux 專屬 cfg 的測試）；`cargo clippy --workspace --all-targets -D warnings`、`cargo fmt --check` 乾淨；`npm run check` 206 個檔案 0／0，`npm test` 59 項通過，`npm run build` 成功
  - [x] CPU 版安裝檔（這台沒有 NVIDIA 顯示卡，只有 SenseVoice）：`tools/build-installer.ps1 -CpuOnly -Jobs 2` → `releases/v2c_0.3.0_x64-setup.exe` 12.1 MiB，SHA-256 `bfd7c4f6274b085d38ca1f30d8700b0147c1f0525c845c680f401ef58f08162a`（已寫進 `releases/SHA256SUMS.txt`）；Defender 掃描安裝檔與 `v2c.exe` 都沒有威脅。GPU 版要在有顯示卡的電腦重建
  - [x] 第 5 節實機確認（CPU 版安裝檔）：套用 TN 預設組態 `key_missing=0`，三個服務在 `config.toml` 都是 `"auto"`；六個服務測試連線全部 ok（tn-qwen 108 ms、tn-tea-asr 431 ms、tn-breeze-asr 5576 ms）。說話輸入 `mode=Dictate` `llm_ms` 373、放開到出字 967 ms；翻譯 `mode=TranslateZhToEn` `llm_ms` 209、804 ms。日誌 0 次 `PolishFellBack`、0 個 WARN／ERROR、沒有中文字（辨識文字）也沒有金鑰；`config.toml` 沒有金鑰欄位
- [x] 2026-11-25 有顯示卡的 Windows 電腦（RTX 2060、CUDA 13.5）拉 main：本機多 24 個 commit、遠端多 4 個，合併成 `8b67f7e`。衝突三個檔案：`llm/openai_compat.rs` 兩邊都保留（依網址關閉思考＋400 重送、`auto` 偵測＋404 重查，合成 `send_chat`，公開介面沒變），`tasks/todo.md` 與 `tasks/human-checklist.md` 兩邊都保留
  - [x] 合併後驗證：`cargo test --workspace` 735 項通過、0 失敗、5 項忽略；`cargo clippy --workspace --all-targets -D warnings`、`cargo fmt --check` 乾淨；`npm run check` 206 個檔案 0／0，`npm test` 59 項通過，`npm run build` 成功
  - [x] GPU（CUDA）版安裝檔：`tools/build-windows.ps1 -Yes` → `releases/v2c_0.3.0_x64-setup.exe` 458.3 MiB，SHA-256 `c2bf047589e58ac1851d470e2c8402260ca5f4ec075bea34234c33aa14779da4`（取代 `SHA256SUMS.txt` 裡 CPU 版那一行）；Defender 掃描安裝檔與 `v2c.exe` 都沒有威脅
  - [x] Android 正式簽章 APK：`tools/build-android.ps1` → `releases/v2c_0.3.0_android.apk` 55.4 MiB，SHA-256 `7437161614db7ceec81296f4d14d4bee7290b778a8d920c413994c361fa4bf48`；16 KB 對齊通過、APK Signature Scheme v2 驗證通過
  - [x] 獨立審查 `openai_compat.rs` 的合併解法（只給 diff，唯讀）：APPROVE，兩邊行為都保留、測試沒有被刪或弱化、公開介面沒有因合併而變
  - [ ] 審查建議（不擋合併）：補一個同時觸發「400 去掉思考欄位重送」與「`auto` 404 重新偵測」的測試；`TemplateKwargs` 註解的「see `complete`」改成 `send_chat`
  - [ ] 🧑 GPU 版安裝檔實機確認（`windows_handover.md` 第 5 節；CPU 版已在另一台驗過）
- [ ] 🧑 Android：把重建的 APK 裝到手機，用 TN／RD 服務各說一句（見 human-checklist）
- [ ] Linux：需要時重建 .deb／AppImage（這次只合併程式，沒有重新打包）
