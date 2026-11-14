package app.v2c.ime.cloud

import androidx.annotation.StringRes
import app.v2c.ime.R
import app.v2c.ime.ffi.ConfigFileExport
import app.v2c.ime.ffi.ConfigFilePreview
import app.v2c.ime.ffi.ImportStatus
import app.v2c.ime.ffi.ImportedService
import app.v2c.ime.ffi.SkipReason
import app.v2c.ime.ffi.V2cFfi
import app.v2c.ime.route.RouteLogic
import app.v2c.ime.route.RoutePrefs
import java.io.IOException
import java.io.InputStream
import java.util.Calendar

/** Outcome of [ConfigFileIo.apply]. Ids only, no keys. */
data class ApplyResult(
    /** Services written (new or changed). */
    val saved: Int,
    /** Services whose settings or key could not be stored (Keystore failure). */
    val failed: List<CloudKind>,
)

/**
 * Import and export of the portable configuration file (plan section 14, `docs/config-file.md`)
 * for the cloud services of the setup page. The rules (what the phone takes, ids, models,
 * route to uses) are decided in Rust ([V2cFfi.parseConfigFile]); this object reads the current
 * settings for it and writes the result through [CloudRepository]. Keys are never exported and
 * never leave this object except into the repository's Keystore vault. Nothing here logs file
 * content or keys.
 */
object ConfigFileIo {
    /** Same limit as the Rust side (`portable::MAX_FILE_BYTES`). */
    const val MAX_BYTES = 256 * 1024

    /** Reads at most [MAX_BYTES] as UTF-8; null when the stream is larger or cannot be read. */
    fun readLimited(input: InputStream): String? {
        val buf = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8 * 1024)
        while (true) {
            val n = try {
                input.read(chunk)
            } catch (_: IOException) {
                return null
            }
            if (n < 0) break
            if (buf.size() + n > MAX_BYTES) return null
            buf.write(chunk, 0, n)
        }
        return String(buf.toByteArray(), Charsets.UTF_8)
    }

    fun storedKeyIds(repo: CloudRepository): List<String> =
        CloudKind.entries.filter { repo.hasKey(it) }.map { it.serviceId }

    /** Parses [text] against the current settings. Blocking (FFI): Dispatchers.IO. */
    fun preview(ffi: V2cFfi, repo: CloudRepository, text: String): ConfigFilePreview =
        ffi.parseConfigFile(text, repo.services().map { it.toConfig() }, storedKeyIds(repo))

    /**
     * Writes the services of [preview] (merge by provider; other services and keys stay) and the
     * routes it names. [typedKeys] maps the phone id (`cloud-gemini` ...) to a key the user
     * pasted; blank is ignored. Rules:
     * - [ImportedService.dropOldKey]: the stored key goes first, so it can never reach a new host.
     * - The file's `route.asr` / `route.polish` / `route.translate` become that purpose's cloud
     *   service ([RouteLogic.applyImport]); "auto" / "LAN" routes stay. A newly added service also
     *   fills purposes that have no cloud service yet, like saving one on the services page.
     * - An unchanged service with nothing new to write is left alone.
     */
    fun apply(
        repo: CloudRepository,
        routes: RoutePrefs,
        preview: ConfigFilePreview,
        typedKeys: Map<String, String>,
    ): ApplyResult {
        var saved = 0
        val failed = mutableListOf<CloudKind>()
        val added = mutableListOf<CloudServiceSettings>()
        for (item in preview.services) {
            val kind = CloudKind.entries.firstOrNull { it.serviceId == item.config.id } ?: continue
            val existing = repo.service(kind)
            val typed = typedKeys[kind.serviceId]?.trim()?.takeIf { it.isNotEmpty() }
            val settings = CloudServiceSettings(
                kind = kind,
                model = item.config.model.ifBlank { kind.suggestedModel },
                asrModel = item.config.asrModel ?: kind.suggestedAsrModel,
                baseUrl = item.config.baseUrl ?: "",
            )
            val nothingToWrite = item.status == ImportStatus.UNCHANGED && existing != null &&
                typed == null && !item.dropOldKey
            if (nothingToWrite) continue
            if (item.dropOldKey) repo.removeKey(kind)
            if (repo.save(settings, typed)) {
                saved++
                if (existing == null) added += settings
            } else {
                failed += kind
            }
        }
        // Only services that really exist now may become a route.
        val present = repo.services().map { it.id }.toSet()
        RouteLogic.applyImport(
            routes,
            preview.copy(
                asrService = preview.asrService?.takeIf { it in present },
                translateService = preview.translateService?.takeIf { it in present },
                polishService = preview.polishService?.takeIf { it in present },
            ),
        )
        added.forEach { RouteLogic.assignNewService(routes, it) }
        return ApplyResult(saved, failed)
    }

    /**
     * The phone's services as file text, with the cloud service of each purpose as its route.
     * Keys are not read at all, only which ids have one.
     */
    fun export(ffi: V2cFfi, repo: CloudRepository, routes: RoutePrefs): ConfigFileExport {
        val services = repo.services()
        val ids = services.map { it.id }.toSet()
        return ffi.exportConfigFile(
            services = services.map { it.toConfig() },
            asrId = routes.asrCloud?.takeIf { it in ids },
            translateId = RouteLogic.cloudServiceOf(routes.translate, routes.translateCloud)?.takeIf { it in ids },
            polishId = RouteLogic.cloudServiceOf(routes.polish, routes.polishCloud)?.takeIf { it in ids },
            storedKeys = storedKeyIds(repo),
        )
    }

    /** `v2c-config-YYYYMMDD.toml` */
    fun defaultFileName(now: Calendar = Calendar.getInstance()): String =
        "v2c-config-%04d%02d%02d.toml".format(
            now.get(Calendar.YEAR),
            now.get(Calendar.MONTH) + 1,
            now.get(Calendar.DAY_OF_MONTH),
        )

    /** Services that get a masked key field: no key yet, or the old key is dropped. */
    fun needingKeys(preview: ConfigFilePreview): List<ImportedService> = preview.services.filter { it.needsKey || it.dropOldKey }

    /** True when applying changes something (a service or a route). */
    fun hasChanges(repo: CloudRepository, routes: RoutePrefs, preview: ConfigFilePreview): Boolean {
        val services = repo.services()
        return preview.services.any { s ->
            s.status != ImportStatus.UNCHANGED || s.needsKey || services.none { it.id == s.config.id }
        } || RouteLogic.importChangesRoutes(routes, preview)
    }

    @StringRes
    fun skipMessage(reason: SkipReason): Int = when (reason) {
        SkipReason.BUILTIN -> R.string.cfg_skip_builtin
        SkipReason.HTTP_ENDPOINT -> R.string.cfg_skip_http
        SkipReason.OFFICIAL_BASE_URL -> R.string.cfg_skip_base_url
        SkipReason.DUPLICATE_PROVIDER -> R.string.cfg_skip_duplicate
    }

    /** Label for an ignored part (`route.polish`, `vocabulary`, ...); null shows the raw name. */
    @StringRes
    fun ignoredLabel(name: String): Int? = when (name) {
        "vocabulary" -> R.string.cfg_ignored_vocab
        "route.asr", "route.translate", "route.polish" -> R.string.cfg_ignored_route_skipped
        "preset.default_keys" -> R.string.cfg_ignored_default_keys
        else -> null
    }

    /** User-facing reason for a rejected file (never echoes file content). */
    @StringRes
    fun errorMessage(code: String): Int = when (code) {
        "too_large" -> R.string.cfg_err_too_large
        "syntax" -> R.string.cfg_err_syntax
        "format_missing", "format_invalid" -> R.string.cfg_err_format
        "format_too_new" -> R.string.cfg_err_too_new
        "unknown_kind" -> R.string.cfg_err_kind
        else -> R.string.cfg_err_other
    }
}
