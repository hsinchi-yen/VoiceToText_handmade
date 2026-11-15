package app.v2c.ime.translate

import app.v2c.ime.asr.EventLog
import app.v2c.ime.ffi.V2cFfi
import app.v2c.ime.ffi.V2cFfiException
import app.v2c.ime.net.Clock
import app.v2c.ime.route.LlmRouter
import app.v2c.ime.route.LlmTarget
import app.v2c.ime.route.RoutePurpose
import app.v2c.ime.route.Unavailable

/** State of the Chinese-to-English key. */
data class TranslateKeyState(val enabled: Boolean) {
    companion object {
        /** The key is usable when the translation route has a service right now (plan section 8.2). */
        fun of(target: LlmTarget): TranslateKeyState = TranslateKeyState(target !is LlmTarget.None)
    }
}

enum class TranslateFailure {
    /** "Auto", no company LAN and no ready cloud service: the keyboard says what is needed. */
    NEEDS_LAN,

    /** Translation is set to the LAN Qwen only and no company LAN is reachable. */
    LAN_ONLY,

    /** Translation is set to a cloud service that is not ready. */
    CLOUD_NOT_READY,
    EMPTY,
    FAILED,
}

sealed interface TranslateResult {
    data class Text(val text: String) : TranslateResult
    data class Failure(val reason: TranslateFailure) : TranslateResult
}

/**
 * Chinese -> English through the translation route (plan section 8.2): "auto" = the current LAN's
 * Qwen, else the route's cloud service; "LAN" = only the Qwen; a cloud service = only that one,
 * also on the company LAN. A source that is not available is reported, never replaced.
 * [translate] blocks; call it on Dispatchers.IO. Never logs text.
 */
class Translator(
    private val ffi: V2cFfi,
    private val router: LlmRouter,
    private val log: EventLog = EventLog { },
    private val clock: Clock = Clock.System,
) {
    fun keyState(): TranslateKeyState = TranslateKeyState.of(router.target(RoutePurpose.TRANSLATE))

    /** Why the translate key cannot be used right now, or null when the route has a service. */
    fun unavailable(): TranslateFailure? =
        (router.target(RoutePurpose.TRANSLATE) as? LlmTarget.None)?.let { failureOf(it.reason) }

    private fun failureOf(reason: Unavailable): TranslateFailure = when (reason) {
        Unavailable.NEEDS_LAN -> TranslateFailure.NEEDS_LAN
        Unavailable.LAN_ONLY -> TranslateFailure.LAN_ONLY
        Unavailable.CLOUD_NOT_READY -> TranslateFailure.CLOUD_NOT_READY
    }

    fun translate(chinese: String): TranslateResult {
        if (chinese.isBlank()) return TranslateResult.Failure(TranslateFailure.EMPTY)
        val target = router.target(RoutePurpose.TRANSLATE)
        val via = router.describe(target)
        val id = when (target) {
            is LlmTarget.None -> {
                log.log("translate unavailable $via")
                return TranslateResult.Failure(failureOf(target.reason))
            }
            is LlmTarget.Lan -> target.serviceId
            is LlmTarget.Cloud -> target.serviceId
        }
        val started = clock.nowMs()
        return try {
            val out = ffi.translate(chinese, id)
            log.log("translate done $via in=${chinese.length} out=${out.length} ms=${clock.nowMs() - started}")
            if (out.isBlank()) TranslateResult.Failure(TranslateFailure.EMPTY) else TranslateResult.Text(out)
        } catch (e: V2cFfiException) {
            log.log("translate failed $via code=${e.code} ms=${clock.nowMs() - started}")
            TranslateResult.Failure(TranslateFailure.FAILED)
        }
    }
}
