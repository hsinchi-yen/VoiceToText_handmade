# Wiring v2c-ffi into apps/android (T2.3)

> **Status (2026-11-12, branch `t2.5-android-release`): wired in `apps/android/app/build.gradle.kts`,
> not yet build-verified** (no JDK/SDK/NDK/cargo-ndk where it was written). Sections 2-4 below are
> implemented as `cargoNdk`, `generateUniffiKotlin` (typed tasks registered through
> `addGeneratedSourceDirectory`) and `copyPresets`; `CARGO_TARGET_DIR`
> (relative = against the repo root) and `~/.cargo/bin` (also `cargo.exe`) are honoured; release
> builds only arm64-v8a, debug adds x86_64; `-Pv2c.skipRust=true` leaves the generated `jniLibs` and bindings empty (lint-style runs only). JNA is
> `net.java.dev.jna:jna:5.19.1@aar` (version in `libs.versions.toml`; 5.19.1 is the latest on Maven
> Central, checked 2026-11-12; the 5.17.0 below was from memory). `app/proguard-rules.pro` holds the
> R8 keep rules (JNA, `uniffi.v2c_ffi`, sherpa-onnx); R8 itself stays off until a minified build is
> smoke-tested. Outputs live under `app/build/` (`v2c-ffi/jniLibs`, `v2c-ffi/assets/presets`, `generated/uniffi`) and are registered per variant with `addGeneratedSourceDirectory`, so there are no `preBuild` hooks and nothing to git-ignore. Build with
> `tools/build-android.sh` / `.ps1` (docs/android-install.md).

`apps/android` is created by T2.1 on another branch. These steps are applied when both
branches are merged. Everything marked "blocked" needs tools the human still has to install
(`cargo-ndk`, the Android rustup targets, the Android SDK/NDK).

## Versions (verified 2026-11-12)

- uniffi 0.32.2, proc-macro mode (`uniffi::setup_scaffolding!()` + `#[uniffi::export]`, no UDL),
  Kotlin bindings generated in **library mode** from the built `.so`/`.dll`.
- Generated package: `uniffi.v2c_ffi`, file `v2c_ffi.kt` (needs JNA at runtime, see below).
- Verified on the host: bindings generate from `v2c_ffi.dll` and contain `AsrPlan`, `AsrHint`,
  `AsrPick`, `AsrSource`, `Lan`, `LanService(s)` and `FfiException`.

## 1. Rust toolchain (human, once)

```sh
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk
```

NDK 28.2 aligns `.so` files to 16 KB pages by default. Verify (below); if a build uses an older
NDK, add `RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"`.

## 2. Build the .so with cargo-ndk

```sh
cargo ndk -t arm64-v8a -t x86_64 -o apps/android/app/src/main/jniLibs build -p v2c-ffi --release
```

Gradle task for `apps/android/app/build.gradle.kts` (runs before `preBuild`):

```kotlin
val cargoNdk by tasks.registering(Exec::class) {
    val repoRoot = rootProject.projectDir.parentFile.parentFile // apps/android -> repo root
    workingDir = repoRoot
    commandLine(
        "cargo", "ndk", "-t", "arm64-v8a", "-t", "x86_64",
        "-o", "${projectDir}/src/main/jniLibs",
        "build", "-p", "v2c-ffi", "--release",
    )
    inputs.dir(repoRoot.resolve("crates/v2c-ffi/src"))
    inputs.dir(repoRoot.resolve("crates/v2c-core/src"))
    outputs.dir("${projectDir}/src/main/jniLibs")
}
```

`CARGO_TARGET_DIR` must stay the shared `C:\Users\lance.tn\.v2ct` (build cache only); the
`.so` ends up in `jniLibs`, which should be git-ignored.

## 3. Generate the Kotlin bindings

Generated sources are never committed: they go to `app/build/generated/uniffi` and are
registered as a source dir. Hand-written Kotlin wrappers live in
`app/src/main/java/app/v2c/ime/ffi/` (the Android package T2.1 uses is `app.v2c.ime`); the
generated code declares `package uniffi.v2c_ffi`.

The library-mode generator reads a built library; use the cargo-ndk output so the bindings match
exactly what ships. The `bindgen` feature keeps the generator out of the Android build.

```kotlin
val generateUniffiKotlin by tasks.registering(Exec::class) {
    dependsOn(cargoNdk)
    val repoRoot = rootProject.projectDir.parentFile.parentFile
    workingDir = repoRoot
    val out = layout.buildDirectory.dir("generated/uniffi")
    // Same directory cargo/cargo-ndk use (the shared build cache, not repo/target).
    val targetDir = System.getenv("CARGO_TARGET_DIR") ?: "target"
    commandLine(
        "cargo", "run", "-p", "v2c-ffi", "--features", "bindgen", "--bin", "uniffi-bindgen", "--",
        "generate",
        "--library", "$targetDir/aarch64-linux-android/release/libv2c_ffi.so",
        "--language", "kotlin", "--out-dir", out.get().asFile.path,
    )
    outputs.dir(out)
}
android.sourceSets["main"].java.srcDir(layout.buildDirectory.dir("generated/uniffi"))
tasks.named("preBuild") { dependsOn(cargoNdk, generateUniffiKotlin) }
```

Host-only check (no NDK needed), as used to verify this crate:

```sh
cargo build -p v2c-ffi
cargo run -p v2c-ffi --features bindgen --bin uniffi-bindgen -- generate \
  --library "$CARGO_TARGET_DIR/debug/v2c_ffi.dll" --language kotlin --out-dir tests/tmp/kt
```

(On Linux/macOS use `libv2c_ffi.so` / `.dylib`.)

Runtime dependency of the generated code: `implementation("net.java.dev.jna:jna:5.17.0@aar")`.
The JNA version is from memory: check the current release when wiring. The `@aar` form is the
Android one.

### R8 / ProGuard (release builds)

Add to `app/proguard-rules.pro`; without them R8 strips JNA/uniffi classes and the app crashes
at the first FFI call:

```
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class uniffi.v2c_ffi.** { *; }
-dontwarn java.awt.**
```

## 4. Preset assets

Copy the two preset files byte for byte; do not edit them:

```kotlin
val copyPresets by tasks.registering(Copy::class) {
    from(rootProject.projectDir.parentFile.parentFile.resolve("apps/desktop/src-tauri/presets")) {
        include("TN_CUSTOM_LLM_ADDR.toml", "RD_CUSTOM_LLM_ADDR.toml")
    }
    into("${projectDir}/src/main/assets/presets")
}
tasks.named("preBuild") { dependsOn(copyPresets) }
```

Kotlin side:

```kotlin
val tn = assets.open("presets/TN_CUSTOM_LLM_ADDR.toml").bufferedReader().readText()
val rd = assets.open("presets/RD_CUSTOM_LLM_ADDR.toml").bufferedReader().readText()
val services = withContext(Dispatchers.IO) { loadLanServices(tn, rd) } // once, at keyboard start
```

## 5. Kotlin usage (all calls are synchronous: use `Dispatchers.IO`)

| Kotlin | Notes |
|--------|-------|
| `toZhTw(text)` | every recognition result goes through it before `commitText` |
| `loadLanServices(tn, rd)` | must succeed before `transcribePcm` / `translate`; throws `FfiException.Config` on a bad file |
| `chooseAsr(lan, cloudReady, systemAvailable, localModelReady, pick)` | pure (see 5.1 for the cloud parts); `AsrPlan.hint` explains an unusable source |
| `lanServiceId(lan, source)` | `Lan.Tn` + `AsrSource.LanTea` -> `"tn-tea-asr"` |
| `transcribePcm(pcmLe: ByteArray, rate: UInt, serviceId)` | 16 kHz mono PCM, 16-bit little-endian bytes (an odd length throws `InvalidAudio`); returns the raw transcript |
| `translate(text, serviceId)` | Qwen service id, e.g. `"tn-qwen"` / `"rd-qwen"`; blank text throws `EmptyText` without a request. Timeout is a fixed 8000 ms, deliberately longer than the desktop `llm_cloud_ms` default of 3000 ms (27B model, no settings page) |
| `polish(text, serviceId)` | (2026-11-15) light polish with a LAN Qwen or cloud service: `v2c_core::prompts::polish` with an empty vocabulary, transcript wrapped like the desktop. Timeout scales with the length like the desktop `scaled_polish_timeout_ms`: 3000 ms (the desktop `llm_cloud_ms` default) plus 10 ms per character beyond 60, capped at 8000 ms. Returns Taiwan Traditional text; blank answer is `BadResponse`, blank input `EmptyText`. Kotlin treats any error as "use `stripFillers`" and never loses the sentence |
| `stripFillers(text)` | (2026-11-15) pure rule-based filler removal (`v2c_core::postprocess::fillers::strip_fillers`), the polish fallback; Kotlin runs `toZhTw` on its result |

Errors arrive as `FfiException` subclasses (codes only, no text).

### 5.1 Cloud services (T2.7)

Kotlin keeps the user's settings and Keystore-decrypted keys; Rust holds them in memory only.
Call `setCloudServices` once at keyboard start and again after every settings change (it replaces
the previous cloud set, never the LAN services; both can be set in any order).

```kotlin
val cfg = CloudServiceConfig(
    id = "cloud-asr",                  // stable id; must not equal a LAN id such as "tn-qwen"
    provider = CloudProvider.GEMINI,   // GEMINI / OPENAI / CLAUDE / CUSTOM
    model = "gemini-3.5-flash-lite",   // text model (translation)
    asrModel = "gemini-3.1-flash-lite", // null / blank = the provider's suggested model
    baseUrl = null,                    // required for CUSTOM; HTTPS only (HTTP on loopback)
    uses = listOf(CloudUse.ASR, CloudUse.TRANSLATE),
    asrTimeoutMs = null,               // optional; e.g. 20000uL for a slow custom endpoint
)
withContext(Dispatchers.IO) { setCloudServices(listOf(cfg), mapOf("cloud-asr" to apiKey)) }

val text = transcribePcm(pcm, 16000u, "cloud-asr")       // same call as the LAN services
val en = translate(zh, "cloud-asr")
val r = withContext(Dispatchers.IO) { testConnection("cloud-asr", CloudUse.ASR) }
if (r.error == null) show("${r.latencyMs} ms") else show(r.error)  // FfiException code values
```

| Kotlin | Notes |
|--------|-------|
| `setCloudServices(services, keys)` | `FfiException.Config` for an empty/duplicate id, an id with leading/trailing whitespace (rejected, not trimmed), an id that is a LAN id, `asrTimeoutMs = 0`, `CUSTOM` without `baseUrl`, or a non-HTTPS `baseUrl` (loopback HTTP is allowed); on failure nothing changes. Empty list clears the cloud services |
| `testConnection(serviceId, purpose)` | returns `TestResult(latencyMs: ULong, error: FfiException?)` (not thrown). ASR sends a generated 1 s tone, translate and polish (`CloudUse.POLISH`, 2026-11-15) send a fixed sentence. Codes: `Unauthorized` (bad key, also a missing key), `RateLimited` (HTTP 429, which includes out-of-quota), `Unreachable` (network), `Unsupported` (endpoint without audio / 404; Claude + ASR), `Timeout`, `Server`, `BadResponse` |
| `transcribePcm` / `translate` / `polish` with a cloud id | `Unsupported` if the service is not set up for that purpose (`uses`; since 2026-11-15 the app sends every capability of a service — `ASR` with a speech model, `TRANSLATE` + `POLISH` with a text model — and its routes, `RoutePrefs`, decide which service serves which purpose) or is Claude + ASR; `Unauthorized` if an official provider has no key. Timeouts: recognition uses the service's `asrTimeoutMs` (default: the global cloud ASR timeout), translation 8000 ms. No redirects are followed |
| `chooseAsr(lan, cloudReady, systemAvailable, localModelReady, pick)` | new `cloudReady` (service set up + key readable + `NET_CAPABILITY_VALIDATED`), `AsrPick.CLOUD`, `AsrSource.CLOUD`, `AsrHint.CLOUD_NOT_READY` (forced cloud but not ready: no silent switch). `AsrPlan` gained `fallback2`: LAN -> `fallback = CLOUD`, `fallback2 = LOCAL` (each only when available; same PCM). `retrySpeak` is true when `fallback` is `NONE` |

`translate` / `transcribePcm` throw `NotLoaded` for an id that is not a cloud id until
`loadLanServices` has succeeded; afterwards an unknown id is `UnknownService`.
Until T2.8, `UniffiV2cFfi.chooseAsr` passes `cloudReady = false` and maps the new enum values to
the old ones.

### 5.2 Configuration file import / export (T5.3)

Both calls are pure (nothing is applied or logged by Rust); Kotlin reads the file through the
Storage Access Framework (max 256 KiB) and writes the result through `CloudRepository`. All file
rules are `v2c_core::portable` (`docs/config-file.md`); the phone mapping is in
`crates/v2c-ffi/src/config_file.rs`.

| Kotlin | Notes |
|--------|-------|
| `parseConfigFile(text, current, storedKeys)` -> `ConfigFilePreview` | `current` = the phone's `CloudServiceConfig`s, `storedKeys` = ids that have a stored key (for `plan_merge`'s `has_key`; the phone has no vocabulary, so it passes an empty one). A bad file is not an exception: `errorCode` (`portable` code such as `unknown_kind`, `format_too_new`, `too_large`) and `errorLine`, everything else empty. Never contains file content |
| `exportConfigFile(services, asrId, translateId, polishId, storedKeys)` -> `ConfigFileExport(text, skipped)` | `portable::export` with `vocab = None`, `from = "android"`. Never writes keys. The ids are each purpose's cloud service (`polishId` added 2026-11-15; null = none). `[route]` lines that stay `local` and `cloud_fallback_to_local` are removed, so importing a phone file on the desktop does not reset those settings. `skipped` = ids that would not pass `parse` (e.g. Custom without `base_url`) |

`ConfigFilePreview`: `services: List<ImportedService>` (`sourceId` = id in the file, `config` with the
phone id, `status` ADDED / UPDATED / UNCHANGED, `needsKey`, `dropOldKey`), `skipped: List<SkippedService>`
(`BUILTIN`, `HTTP_ENDPOINT`, `OFFICIAL_BASE_URL`, `DUPLICATE_PROVIDER`), `asrService` / `translateService` /
`polishService` (phone ids; `polishService` added 2026-11-15), `ignored` (names only: unknown sections
and fields, `vocabulary`, `preset.default_keys`, `route.asr` / `route.translate` / `route.polish` whose
service was skipped), `title`, `exportedFrom`.

Mapping from the file onto the phone's fixed ids (`cloud-gemini`, `cloud-openai`, `cloud-claude`,
`cloud-custom`; one service per provider):

1. Skipped: id equal to a built-in TN / RD LAN id (`BUILTIN`), `open_ai_compat` without an `https://`
   `base_url` (`HTTP_ENDPOINT`), an official kind with its own `base_url` (`OFFICIAL_BASE_URL`).
2. Per provider (`gemini` -> `cloud-gemini`, `open_ai` -> `cloud-openai`, `claude` -> `cloud-claude`,
   `open_ai_compat` -> `cloud-custom`) one file service is kept: the one named by `route.asr`, else by
   `route.translate`, else by `route.polish`, else the first; the others are `DUPLICATE_PROVIDER`.
3. Models the file leaves out get `route::suggested_models` before comparing, so an identical service
   is `UNCHANGED`. Names are dropped (the phone has none). The key rules come from `plan_merge`: official
   providers always need a key; a Custom endpoint only when `needs_key` lists it; `default_keys` is not
   used on the phone; a changed endpoint sets `dropOldKey`.
4. `route.asr` / `route.translate` / `route.polish` set `asrService` / `translateService` /
   `polishService` and `config.uses` (ASR / TRANSLATE / POLISH) of the kept service; `local` or a
   skipped service sets nothing. Since 2026-11-15 Kotlin no longer stores uses per service: it makes the
   named service that purpose's cloud service in its routes (`RouteLogic.applyImport`; an "auto" or
   "LAN Qwen" route keeps its mode, a forced cloud route follows the file). The polish switch is not in
   the file and is never turned on by an import.

## 6. Verification checklist

Done on the host: `cargo test -p v2c-ffi`, `cargo clippy --workspace --all-targets -- -D warnings`,
`cargo fmt --all --check`, Kotlin binding generation from the host library.

Blocked: tools not installed (human installs, then run):

- `cargo ndk -t arm64-v8a build -p v2c-ffi --release` (blocked: cargo-ndk / Android targets not installed)
- `cd apps/android && ./gradlew assembleDebug` (blocked: needs the T2.1 branch, SDK, NDK)
- `zipalign -c -P 16 -v 4 <apk>` and a check that the APK contains `lib/arm64-v8a/libv2c_ffi.so`
  (blocked: Android SDK build-tools not installed)
- Kotlin calls `toZhTw` on a device/emulator (blocked: depends on the APK)
