package app.v2c.ime.route

import app.v2c.ime.asr.EventLog
import app.v2c.ime.cloud.CloudRouting
import app.v2c.ime.ffi.V2cFfi
import app.v2c.ime.ffi.V2cFfiException
import app.v2c.ime.net.Clock
import app.v2c.ime.net.LanCatalog
import app.v2c.ime.net.LanDetector

/**
 * Picks the service for polish and translation from the routes, the cached LAN detection and the
 * cloud readiness (plan section 8.2). Never probes and never blocks.
 */
class LlmRouter(
    private val prefs: RoutePrefs,
    private val detector: LanDetector,
    private val catalog: LanCatalog,
    private val cloud: CloudRouting,
) {
    fun target(purpose: RoutePurpose): LlmTarget {
        val lan = detector.current()
        return RouteLogic.resolve(
            prefs.route(purpose),
            prefs.cloudFallback(purpose),
            lan,
            catalog.llmServiceId(lan),
            cloud::llmReady,
        )
    }

    /** Log tag without text: `lan=TN` or `cloud=Claude`. */
    fun describe(target: LlmTarget): String = when (target) {
        is LlmTarget.Lan -> "lan=${target.site}"
        is LlmTarget.Cloud -> "cloud=${cloud.label(target.serviceId) ?: "?"}"
        is LlmTarget.None -> "none=${target.reason}"
    }
}

/**
 * Optional polish after recognition (dictation only, never the translate key). With polish on, the
 * text goes to the polish route's service (FFI `polish`, length-scaled timeout); on any failure, an
 * empty answer or no usable service it falls back to the rule-based filler removal, like the
 * desktop. Never fails and never loses the sentence. Blocking: Dispatchers.IO. Logs lengths,
 * milliseconds, the service kind and error codes only.
 */
class Polisher(
    private val ffi: V2cFfi,
    private val prefs: RoutePrefs,
    private val router: LlmRouter,
    private val log: EventLog = EventLog { },
    private val clock: Clock = Clock.System,
) {
    fun polish(text: String): String {
        if (!prefs.polishOn || text.isBlank()) return text
        val target = router.target(RoutePurpose.POLISH)
        val via = router.describe(target)
        val id = target.serviceId
        if (id != null) {
            val started = clock.nowMs()
            try {
                val out = ffi.polish(text, id)
                val ms = clock.nowMs() - started
                if (out.isNotBlank()) {
                    log.log("polish done $via in=${text.length} out=${out.length} ms=$ms")
                    return out
                }
                log.log("polish empty $via ms=$ms fallback=rules")
            } catch (e: V2cFfiException) {
                log.log("polish failed $via code=${e.code} ms=${clock.nowMs() - started} fallback=rules")
            }
        } else {
            log.log("polish unavailable $via fallback=rules")
        }
        return rules(text)
    }

    /** Rule-based filler removal, then zh-TW (both pure FFI calls); the input on any error. */
    private fun rules(text: String): String = try {
        val stripped = ffi.stripFillers(text)
        if (stripped.isBlank()) text else ffi.toZhTw(stripped)
    } catch (e: V2cFfiException) {
        log.log("polish rules failed code=${e.code}")
        text
    }
}
