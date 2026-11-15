package app.v2c.ime.cloud

import androidx.annotation.StringRes
import app.v2c.ime.R
import app.v2c.ime.ffi.CloudModelChoices
import app.v2c.ime.ffi.CloudUse
import app.v2c.ime.ffi.FfiErrorCode
import app.v2c.ime.ffi.V2cFfi
import app.v2c.ime.ffi.V2cFfiException
import java.net.URI

/** Why a draft cannot be saved or tested yet. */
enum class DraftProblem(@StringRes val message: Int) {
    KEY_MISSING(R.string.cloud_problem_key),
    MODEL_MISSING(R.string.cloud_problem_model),
    BASE_URL_INVALID(R.string.cloud_problem_base_url),
}

/** Result of testing one use of a draft service. */
data class UseTestResult(val use: CloudUse, val latencyMs: Long, val error: FfiErrorCode?)

/**
 * Result of testing a draft: one entry per tested use, plus the service's model list for the two
 * model pickers when a use passed (null when nothing passed or the list could not be read).
 */
data class DraftTest(val results: List<UseTestResult>, val models: CloudModelChoices?)

/** Pure rules of the cloud setup page (no Android UI), unit tested. */
object CloudSetupLogic {

    /**
     * First problem that stops the draft from being tested or saved, or null. [keyAvailable] is
     * true when a key was typed or one is already stored. An official provider needs its text
     * model; a custom endpoint needs at least one model (text or speech).
     */
    fun validate(draft: CloudServiceSettings, keyAvailable: Boolean): DraftProblem? = when {
        draft.kind.keyRequired && !keyAvailable -> DraftProblem.KEY_MISSING
        draft.kind != CloudKind.CUSTOM && draft.model.isBlank() -> DraftProblem.MODEL_MISSING
        draft.kind == CloudKind.CUSTOM && draft.model.isBlank() && draft.asrModel.isBlank() ->
            DraftProblem.MODEL_MISSING
        draft.kind == CloudKind.CUSTOM && !validCustomUrl(draft.baseUrl) -> DraftProblem.BASE_URL_INVALID
        else -> null
    }

    /** What a connection test checks: recognition when the service can, and the text model. */
    fun testedUses(service: CloudServiceSettings): List<CloudUse> = listOfNotNull(
        CloudUse.ASR.takeIf { service.hasAsr },
        CloudUse.TRANSLATE.takeIf { service.hasLlm },
    )

    /** Mirrors the FFI rule: HTTPS, or plain HTTP on loopback only. */
    fun validCustomUrl(url: String): Boolean {
        val uri = try {
            URI(url.trim())
        } catch (_: java.net.URISyntaxException) {
            return false
        }
        val host = uri.host?.lowercase() ?: return false
        return when (uri.scheme?.lowercase()) {
            "https" -> true
            "http" -> host == "localhost" || host == "127.0.0.1" || host == "[::1]" || host == "::1"
            else -> false
        }
    }

    /** "••••abcd" for a stored key. */
    fun maskedKey(lastFour: String?): String? = lastFour?.let { "••••$it" }

    /** Short, user-facing reason for a failed test (never contains the key or a server message). */
    @StringRes
    fun testErrorMessage(code: FfiErrorCode): Int = when (code) {
        FfiErrorCode.UNAUTHORIZED -> R.string.cloud_test_unauthorized
        FfiErrorCode.RATE_LIMITED -> R.string.cloud_test_rate_limited
        FfiErrorCode.UNREACHABLE -> R.string.cloud_test_unreachable
        FfiErrorCode.UNSUPPORTED -> R.string.cloud_test_unsupported
        FfiErrorCode.TIMEOUT -> R.string.cloud_test_timeout
        FfiErrorCode.SERVER -> R.string.cloud_test_server
        FfiErrorCode.BAD_RESPONSE -> R.string.cloud_test_bad_response
        FfiErrorCode.CONFIG -> R.string.cloud_test_config
        else -> R.string.cloud_test_other
    }

    /**
     * Pushes [draft] (with [typedKey], else the stored key from [saved]) next to the other saved
     * services into the FFI, then tests recognition and the text model ([testedUses]); once one
     * passed (the key works), also reads the service's model list. Blocking: Dispatchers.IO. The
     * caller must reload the saved set afterwards ([CloudRuntime.reload]) because the draft stays
     * in Rust memory until then.
     */
    fun testDraft(
        ffi: V2cFfi,
        draft: CloudServiceSettings,
        typedKey: String?,
        saved: CloudSnapshot,
    ): DraftTest {
        val uses = testedUses(draft)
        val clean = draft
        val configs = saved.services.filter { it.kind != draft.kind && it.capabilities().isNotEmpty() }
            .map { it.toConfig() } + clean.toConfig()
        val keys = HashMap(saved.keysForFfi())
        keys.remove(clean.id)
        val key = typedKey?.trim()?.takeIf { it.isNotEmpty() } ?: saved.keysForFfi()[clean.id]
        if (key != null) keys[clean.id] = key
        val results = try {
            ffi.setCloudServices(configs, keys)
            uses.map {
                val r = ffi.testConnection(clean.id, it)
                UseTestResult(it, r.latencyMs, r.error)
            }
        } catch (e: V2cFfiException) {
            return DraftTest(uses.map { UseTestResult(it, 0, e.code) }, null)
        }
        val models = if (results.any { it.error == null }) {
            try {
                ffi.cloudModels(clean.id).takeIf { it.asr.isNotEmpty() || it.text.isNotEmpty() }
            } catch (_: V2cFfiException) {
                null
            }
        } else {
            null
        }
        return DraftTest(results, models)
    }
}
