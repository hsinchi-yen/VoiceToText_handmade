package app.v2c.ime.cloud

import app.v2c.ime.asr.EventLog
import app.v2c.ime.ffi.V2cFfi
import app.v2c.ime.ffi.V2cFfiException
import app.v2c.ime.route.InMemoryRoutePrefs
import app.v2c.ime.route.RoutePrefs

/** True when the default network has `NET_CAPABILITY_VALIDATED` (plan section 8.3). */
fun interface NetworkValidity {
    fun isValidated(): Boolean
}

/**
 * What the recognition router, the text routes and the keyboard UI ask about the cloud services.
 * [None] is used when nothing is configured, which keeps today's behaviour unchanged.
 */
interface CloudRouting {
    /** The recognition cloud service (routes) is set up: the keyboard menu lists "cloud". */
    val asrConfigured: Boolean

    /** Recognition is configured, its key is readable and the network is validated. */
    fun asrReady(): Boolean

    /** FFI service id for recognition, or null when none is configured. */
    fun asrServiceId(): String?

    /** Chip text, e.g. "Gemini"; null when none is configured. */
    fun asrLabel(): String?

    /** Cloud service [id] has a text model, is loaded, its key is readable and the network is validated. */
    fun llmReady(id: String): Boolean

    /** Display name of a configured service ("Claude"), null when [id] is not configured. */
    fun label(id: String): String?

    object None : CloudRouting {
        override val asrConfigured = false
        override fun asrReady() = false
        override fun asrServiceId(): String? = null
        override fun asrLabel(): String? = null
        override fun llmReady(id: String) = false
        override fun label(id: String): String? = null
    }
}

/**
 * Production [CloudRouting]: reads [CloudRepository], hands the services and keys to the FFI in
 * [reload], and answers readiness from the loaded snapshot plus the live network state. Which
 * service does recognition comes from [routes] (read live). [reload] blocks (Keystore, FFI);
 * call it on Dispatchers.IO. Logs provider names only.
 */
class CloudRuntime(
    private val repository: CloudRepository,
    private val ffi: V2cFfi,
    private val network: NetworkValidity,
    private val log: EventLog = EventLog { },
    private val routes: RoutePrefs = InMemoryRoutePrefs(),
) : CloudRouting {

    @Volatile private var snapshot: CloudSnapshot = CloudSnapshot.EMPTY

    /** The last [reload] reached the FFI (or there was nothing to send). */
    @Volatile private var loaded = false

    @Volatile private var everPushed = false

    /**
     * Re-reads settings and keys and calls `set_cloud_services`. Returns [loaded]. [force] pushes
     * even an empty set that was never pushed (clears a tested-but-unsaved draft in Rust memory).
     * Never throws: a failing Keystore or storage means "not ready".
     */
    fun reload(force: Boolean = false): Boolean {
        val snap = try {
            repository.snapshot()
        } catch (e: Exception) {
            log.log("cloud load failed type=${e.javaClass.simpleName}")
            snapshot = CloudSnapshot.EMPTY
            loaded = false
            return false
        }
        snapshot = snap
        if (snap.services.isEmpty() && !everPushed && !force) {
            loaded = true
            return true
        }
        loaded = try {
            ffi.setCloudServices(snap.configs(), snap.keysForFfi())
            everPushed = true
            true
        } catch (e: V2cFfiException) {
            log.log("cloud load failed code=${e.code}")
            false
        }
        log.log(
            "cloud load services=${snap.services.size} " +
                "kinds=${snap.services.joinToString(",") { it.kind.label }} loaded=$loaded",
        )
        return loaded
    }

    /** The recognition service named by the routes, when it is configured and can recognise. */
    private fun asrService(): CloudServiceSettings? =
        routes.asrCloud?.let { snapshot.service(it) }?.takeIf { it.hasAsr }

    override val asrConfigured: Boolean get() = asrService() != null

    override fun asrReady(): Boolean = asrService()?.let { usable(it) } == true

    override fun asrServiceId(): String? = asrService()?.id

    override fun asrLabel(): String? = asrService()?.kind?.label

    override fun llmReady(id: String): Boolean = snapshot.service(id)?.takeIf { it.hasLlm }?.let { usable(it) } == true

    override fun label(id: String): String? = snapshot.service(id)?.kind?.label

    private fun usable(service: CloudServiceSettings): Boolean =
        loaded && snapshot.keyReadable(service) && network.isValidated()
}
