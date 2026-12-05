# Linux 交接：1.12.0（xAI Grok＋設定 UI 精簡）

> 2026-12-05 在 Windows（RTX 2060／CUDA 13.5）完成並通過測試。這份文件給 **Linux 上的 AI agent**（Ubuntu 22.04／GNOME 42 Wayland，IBus 路線）：拉程式、驗證、重建 `.deb`／AppImage，並做必要的回歸。
> 上一輪 Linux 0.3.0 介面精簡交接見 `git show` 歷史中較舊的 `linux_handover.md`；遠端 vLLM／`"auto"` 見 `windows_handover.md`。

## 1. 結論先講

| 項目 | 說明 |
|------|------|
| 版本 | **1.12.0**（workspace、`tauri.conf.json`、Android `versionName`／`versionCode=4`） |
| 這次主題 | 一等公民 **xAI Grok**（語音辨識＋潤飾／中翻英）；設定／服務 UI 文案精簡；**不做 TTS 播放**（結果仍打字進游標） |
| Windows／Android | 已建好：`releases/v2c_1.12.0_x64-setup.exe`、`releases/v2c_1.12.0_android.apk`（見 `releases/SHA256SUMS.txt`） |
| Linux 要做 | `git pull`（或拿到含本交接的 commit）→ 測試 → `tools/build-linux.sh` 產出 `releases/linux/` 的 1.12.0 安裝檔 |
| 公開介面 | `v2c-core::config::CloudKind` 新增 **`Xai`**（serde `xai`）。匯入／匯出與 Android FFI `CloudProvider::Xai` 已對齊 |

## 2. 這次改了什麼（給 agent 對照 diff）

### 2.1 Core／FFI

| 路徑 | 內容 |
|------|------|
| `crates/v2c-core/src/config.rs` | `CloudKind::Xai` |
| `crates/v2c-core/src/asr/xai.rs`（新） | `XaiAsr`：`POST {base}/stt` multipart（`model`、可選 `keyterm`、WAV `file` 最後）；**不是** `/audio/transcriptions` |
| `crates/v2c-core/src/route.rs` | `default_base_url` → `https://api.x.ai/v1`；建議模型 ASR `grok-voice-transcribe-2.0`、LLM `grok-4.3`；`build_asr`／LLM／`list_models` |
| `crates/v2c-core/src/llm/openai_compat.rs` | `api.x.ai` → `reasoning_effort: "none"`；400 再試 `"low"`，再失敗才省略並記住；`MIN_MAX_TOKENS` 64→128 |
| `crates/v2c-core/src/portable.rs` | toml `kind = "xai"` |
| `crates/v2c-ffi/src/services.rs`、`config_file.rs` | `CloudProvider::Xai`、手機 id `cloud-xai`、模型依用途分流 |

### 2.2 桌面／Android／文件

| 路徑 | 內容 |
|------|------|
| `apps/desktop/.../commands/{cloud,settings,config_io}.rs` | 精靈 kinds、標籤、金鑰頁、`models_by_purpose` |
| `apps/desktop/ui/cloud-setup/{Wizard,ServiceList,guides}.js` 等 | Grok 卡片、預勾三用途、模型說明；服務清單用途標籤 |
| `apps/android/.../CloudModels.kt` 等 | `CloudKind.XAI`、字串、Uniffi 對應 |
| `docs/cloud-models.md`、`docs/cloud-setup.md`、`README.md` | Grok 設定與「不做 TTS」 |
| `tasks/human-checklist.md` | 「1.12.0 — xAI Grok」人工項 |

### 2.3 刻意不做

- TTS／重發音、音訊播放、新熱鍵  
- 全站視覺大翻修  
- 本輪 **未** 在 Linux 重建安裝檔（交給你）

## 3. 在 Linux 上的步驟

```bash
cd ~/<repo>
git pull    # 或 checkout 含「1.12.0 Grok」的 commit；確認 Cargo.toml version = "1.12.0"

# 規則見 AGENTS.md：回覆用繁體中文；不要裝系統套件；測試產物放 tests/tmp/
cargo test --workspace
cargo clippy --workspace --all-targets -- -D warnings
cargo fmt --all --check
cd apps/desktop && npm ci && npm run check && npm test && npm run build && cd ../..

bash tools/build-linux.sh --check
bash tools/build-linux.sh
# 預期覆蓋／產出 releases/linux/v2c_1.12.0_amd64.deb、.AppImage、SHA256SUMS.txt
```

**Windows 上已驗證（參考，Linux 數量會因 cfg 不同）：**

- `cargo test -p v2c-core -p v2c-ffi`：330 通過  
- `cargo clippy -p v2c-core -p v2c-ffi --all-targets -- -D warnings`：乾淨  
- Windows GPU 安裝檔與 Android APK 已寫入 `releases/SHA256SUMS.txt`

Linux 上 `cargo test --workspace` 應**零失敗**；通過／忽略筆數可比 Windows 多（Linux 專屬測試）。

## 4. Linux 實機／回歸重點

### 4.1 共用行為（必做，能從日誌確認的優先）

1. 服務 → 新增服務 → 應看到 **「xAI Grok」**（與 Gemini／OpenAI／Claude／自訂並列）。  
2. 若有 `XAI_API_KEY`：貼金鑰 → 模型預填 `grok-voice-transcribe-2.0`／`grok-4.3` → 測試連線（辨識＋文字）→ 儲存；用途可預勾三項。  
3. **不要**用「自訂相容端點」指 `https://api.x.ai/v1` 做語音辨識（沒有 `/audio/transcriptions`，會 Unsupported）。  
4. 按住右 Ctrl（IBus 輸入來源為 v2c）說話：文字進游標；右 Ctrl+Shift：中翻英。日誌只有長度／毫秒／provider，**無**金鑰與辨識文字。  
5. 無 Grok 金鑰時：至少確認精靈 UI、匯入 `kind = "xai"` 的設定檔預覽不炸，且 TN／RD 預設組態與 SenseVoice 備援仍可用。

### 4.2 Linux 專屬（與以往相同）

- Wayland：**沒有**浮動標籤，改通知；正常說話不應狂跳通知。  
- IBus：輸入來源要切到「v2c 語音輸入」熱鍵才會生效（見 `docs/linux-setup.md`）。  
- `[gpu] enabled = false`；本機辨識是遠端 TEA＋SenseVoice，不是 Breeze／TEA GPU。

結果記到 `tasks/todo.md` 與 `tasks/human-checklist.md`（可新增「1.12.0 Linux 打包」小節）。

## 5. 給在 Linux 上接手的 agent（提示詞）

把下面整段貼給 Linux 上的 Claude Code／Cursor agent：

```text
你在 v2c repo（Typeless 式語音輸入；Rust workspace＋Tauri v2 桌面＋IBus）的 Linux 機器上，把目前含 1.12.0 xAI Grok 的程式重新打包成 Linux 安裝檔並驗證。環境：Ubuntu 22.04／GNOME 42 Wayland。

先讀：AGENTS.md、CLAUDE.md、linux_handover.md（本檔全部）、docs/linux-setup.md、docs/cloud-models.md（Grok 節）。回覆用繁體中文（台灣）。

依序：
1. git pull（或確認 HEAD 的 Cargo.toml 為 version = "1.12.0"，且有 crates/v2c-core/src/asr/xai.rs）。
2. 照 linux_handover.md 第 3 節跑完：cargo test --workspace、clippy -D warnings、fmt --check、apps/desktop 的 npm ci／check／test／build、bash tools/build-linux.sh --check 與 build-linux.sh。每條回報 exit code 與摘要。
3. 失敗時：先判斷是否 Linux 專屬；開分支 t1.12-linux-fix 在 worktree 只修必要處、不改 Windows 行為；獨立審查（只給 diff＋本交接檔）通過後再請人類核准合併。
4. 安裝檔只放 releases/linux/，更新該目錄 SHA256SUMS.txt；不要 commit 安裝檔本體。回報 .deb／AppImage 大小與 SHA-256。
5. 安裝前先問人類能不能關掉正在用的 v2c；sudo 指令列給人類自己跑。
6. 第 4 節需要人類目視或貼 xAI 金鑰的，列清單，不要假裝做過。
7. 結果寫進 tasks/todo.md 與 tasks/human-checklist.md；commit／push 前先問人類。

規則：不要裝系統套件（缺什麼列 apt 指令）；測試產物放 tests/tmp/；日誌與回報禁止金鑰、詞庫、辨識／潤飾文字；與 v2cplan.md／tasks/plan.md 衝突就停下。記住：Grok ASR 是 /v1/stt，不是 OpenAI transcriptions；本版無 TTS 播放。
```

## 6. Windows／Android 已交付 SHA-256（參考）

```
ef883d8d2c75f3b9bd361d12714b83114f93becd1d04ff014a9654235cc34344  v2c_1.12.0_x64-setup.exe
86ca7d28d82bcc4c4409e85ea6d470a4b40b8b570b17fabd085053eb8d3caf78  v2c_1.12.0_android.apk
```

（以 repo 內 `releases/SHA256SUMS.txt` 為準；安裝檔通常 git-ignore，不上版控。）
