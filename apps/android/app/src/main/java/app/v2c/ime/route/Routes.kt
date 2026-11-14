package app.v2c.ime.route

import app.v2c.ime.asr.SourceMenuState
import app.v2c.ime.asr.SourcePrefs
import app.v2c.ime.cloud.CloudKind
import app.v2c.ime.cloud.CloudRepository
import app.v2c.ime.cloud.CloudServiceSettings
import app.v2c.ime.ffi.AsrPick
import app.v2c.ime.ffi.CloudUse
import app.v2c.ime.ffi.ConfigFilePreview
import app.v2c.ime.ffi.LanSite

/**
 * Who handles a text purpose (polish, translation), like the desktop's 「各用途由誰處理」.
 * Stored as `auto` / `lan` / `cloud:<id>`.
 */
sealed interface LlmRoute {
    /** The company LAN's Qwen; without a LAN the purpose's cloud service (if any). */
    data object Auto : LlmRoute

    /** Only the company LAN's Qwen. */
    data object Lan : LlmRoute

    /** Only this cloud service, also on the company LAN. */
    data class Cloud(val id: String) : LlmRoute

    fun encode(): String = when (this) {
        Auto -> AUTO
        Lan -> LAN
        is Cloud -> CLOUD_PREFIX + id
    }

    companion object {
        private const val AUTO = "auto"
        private const val LAN = "lan"
        private const val CLOUD_PREFIX = "cloud:"

        /** Unknown or missing values mean [Auto]. */
        fun parse(value: String?): LlmRoute = when {
            value == LAN -> Lan
            value != null && value.startsWith(CLOUD_PREFIX) && value.length > CLOUD_PREFIX.length ->
                Cloud(value.removePrefix(CLOUD_PREFIX))
            else -> Auto
        }
    }
}

/** The three purposes of the settings page. */
enum class RoutePurpose { ASR, POLISH, TRANSLATE }

/**
 * Route settings (SharedPreferences in production, [InMemoryRoutePrefs] in tests). The recognition
 * pick itself stays in [SourcePrefs.pick] (`v2c_source/pick`), shared with the keyboard's chip.
 */
interface RoutePrefs {
    /** The one-time migration from the per-service `uses` of older versions has run. */
    var migrated: Boolean

    /** Cloud service for recognition: the cloud step of "auto" and the forced "cloud" pick. */
    var asrCloud: String?

    /** Polish after recognition; off by default. */
    var polishOn: Boolean
    var polish: LlmRoute

    /** Polish service when [polish] is [LlmRoute.Auto] and no LAN is reachable. */
    var polishCloud: String?
    var translate: LlmRoute

    /** Translation service when [translate] is [LlmRoute.Auto] and no LAN is reachable. */
    var translateCloud: String?
}

class InMemoryRoutePrefs(
    override var migrated: Boolean = true,
    override var asrCloud: String? = null,
    override var polishOn: Boolean = false,
    override var polish: LlmRoute = LlmRoute.Auto,
    override var polishCloud: String? = null,
    override var translate: LlmRoute = LlmRoute.Auto,
    override var translateCloud: String? = null,
) : RoutePrefs

fun RoutePrefs.route(purpose: RoutePurpose): LlmRoute = when (purpose) {
    RoutePurpose.POLISH -> polish
    RoutePurpose.TRANSLATE -> translate
    RoutePurpose.ASR -> LlmRoute.Auto
}

fun RoutePrefs.cloudFallback(purpose: RoutePurpose): String? = when (purpose) {
    RoutePurpose.ASR -> asrCloud
    RoutePurpose.POLISH -> polishCloud
    RoutePurpose.TRANSLATE -> translateCloud
}

fun RoutePrefs.setRoute(purpose: RoutePurpose, route: LlmRoute) {
    when (purpose) {
        RoutePurpose.POLISH -> polish = route
        RoutePurpose.TRANSLATE -> translate = route
        RoutePurpose.ASR -> Unit
    }
}

fun RoutePrefs.setCloudFallback(purpose: RoutePurpose, id: String?) {
    when (purpose) {
        RoutePurpose.ASR -> asrCloud = id
        RoutePurpose.POLISH -> polishCloud = id
        RoutePurpose.TRANSLATE -> translateCloud = id
    }
}

/** Why a text purpose cannot be served right now. */
enum class Unavailable {
    /** "Auto", no company LAN and no ready cloud service for this purpose. */
    NEEDS_LAN,

    /** "LAN Qwen" only, and the company LAN is not reachable. */
    LAN_ONLY,

    /** A cloud service was chosen but it is not ready (no network, key or settings). */
    CLOUD_NOT_READY,
}

/** Where one polish or translation call goes. */
sealed interface LlmTarget {
    /** FFI service id to call, null for [None]. */
    val serviceId: String?

    data class Lan(override val serviceId: String, val site: LanSite) : LlmTarget
    data class Cloud(override val serviceId: String) : LlmTarget
    data class None(val reason: Unavailable) : LlmTarget {
        override val serviceId: String? get() = null
    }
}

/** Pure rules of the routes (no Android), unit tested. */
object RouteLogic {

    /**
     * Resolves a text purpose: [lanLlmId] is the reachable LAN's Qwen (null when no LAN), and
     * [cloudReady] says whether a cloud service can be called now. A forced source that is not
     * available is reported, never silently replaced.
     */
    fun resolve(
        route: LlmRoute,
        cloudFallback: String?,
        lan: LanSite,
        lanLlmId: String?,
        cloudReady: (String) -> Boolean,
    ): LlmTarget = when (route) {
        LlmRoute.Auto -> when {
            lanLlmId != null -> LlmTarget.Lan(lanLlmId, lan)
            cloudFallback != null && cloudReady(cloudFallback) -> LlmTarget.Cloud(cloudFallback)
            else -> LlmTarget.None(Unavailable.NEEDS_LAN)
        }
        LlmRoute.Lan ->
            if (lanLlmId != null) LlmTarget.Lan(lanLlmId, lan) else LlmTarget.None(Unavailable.LAN_ONLY)
        is LlmRoute.Cloud ->
            if (cloudReady(route.id)) LlmTarget.Cloud(route.id) else LlmTarget.None(Unavailable.CLOUD_NOT_READY)
    }

    /**
     * First start of this version: derive the routes from the per-service `uses` of the older
     * version so nothing changes ("auto" translation, same cloud services). Polish stays off; its
     * cloud service starts as the translation one (only used once polish is turned on).
     */
    fun migrate(
        prefs: RoutePrefs,
        services: List<CloudServiceSettings>,
        legacyUses: (CloudKind) -> Set<CloudUse>,
    ): Boolean {
        if (prefs.migrated) return false
        val asr = services.firstOrNull { CloudUse.ASR in legacyUses(it.kind) && it.hasAsr }?.id
        val translate = services.firstOrNull { CloudUse.TRANSLATE in legacyUses(it.kind) && it.hasLlm }?.id
        prefs.asrCloud = asr
        prefs.translate = LlmRoute.Auto
        prefs.translateCloud = translate
        prefs.polishOn = false
        prefs.polish = LlmRoute.Auto
        prefs.polishCloud = translate
        prefs.migrated = true
        return true
    }

    /** [migrate] from the stored services; blocking (preferences), call off the main thread. */
    fun ensureMigrated(prefs: RoutePrefs, repo: CloudRepository): Boolean =
        !prefs.migrated && migrate(prefs, repo.services(), repo::legacyUses)

    /**
     * A service was just added: it becomes the cloud service of every purpose that has none yet
     * (recognition only when it can recognise). Returns the purposes it was assigned to, for the
     * one-line note on the services page.
     */
    fun assignNewService(prefs: RoutePrefs, service: CloudServiceSettings): List<RoutePurpose> {
        val assigned = mutableListOf<RoutePurpose>()
        if (prefs.asrCloud == null && service.hasAsr) {
            prefs.asrCloud = service.id
            assigned += RoutePurpose.ASR
        }
        if (prefs.polishCloud == null && service.hasLlm) {
            prefs.polishCloud = service.id
            assigned += RoutePurpose.POLISH
        }
        if (prefs.translateCloud == null && service.hasLlm) {
            prefs.translateCloud = service.id
            assigned += RoutePurpose.TRANSLATE
        }
        return assigned
    }

    /**
     * Drops references to services that are gone (or lost the capability): a cloud service of a
     * purpose becomes "none", a forced cloud route goes back to "auto", and a forced cloud pick on
     * the keyboard falls back like an unchecked source.
     */
    fun prune(prefs: RoutePrefs, source: SourcePrefs, services: List<CloudServiceSettings>) {
        val asrIds = services.filter { it.hasAsr }.map { it.id }.toSet()
        val llmIds = services.filter { it.hasLlm }.map { it.id }.toSet()
        if (prefs.asrCloud != null && prefs.asrCloud !in asrIds) prefs.asrCloud = null
        if (prefs.polishCloud != null && prefs.polishCloud !in llmIds) prefs.polishCloud = null
        if (prefs.translateCloud != null && prefs.translateCloud !in llmIds) prefs.translateCloud = null
        (prefs.polish as? LlmRoute.Cloud)?.let { if (it.id !in llmIds) prefs.polish = LlmRoute.Auto }
        (prefs.translate as? LlmRoute.Cloud)?.let { if (it.id !in llmIds) prefs.translate = LlmRoute.Auto }
        if (prefs.asrCloud == null && source.pick == AsrPick.CLOUD) {
            source.pick = SourceMenuState.fallbackPick(AsrPick.CLOUD, cloudConfigured = false, enabled = source.enabledPicks)
        }
    }

    /**
     * The settings page's recognition dropdown: the same setting as the keyboard's chip. A cloud
     * entry also sets the recognition cloud service. The chosen source is listed in the keyboard's
     * menu (otherwise the keyboard would switch away from it).
     */
    fun selectAsr(source: SourcePrefs, prefs: RoutePrefs, pick: AsrPick, cloudId: String? = null) {
        if (pick == AsrPick.CLOUD) {
            if (cloudId == null) return
            prefs.asrCloud = cloudId
        }
        if (pick !in source.enabledPicks) source.enabledPicks = source.enabledPicks + pick
        source.pick = pick
    }

    /** The purposes that currently use cloud service [id] (for the card summary on the services page). */
    fun usedFor(prefs: RoutePrefs, pick: AsrPick, id: String): List<RoutePurpose> = listOfNotNull(
        RoutePurpose.ASR.takeIf { prefs.asrCloud == id && (pick == AsrPick.AUTO || pick == AsrPick.CLOUD) },
        RoutePurpose.POLISH.takeIf { prefs.polishOn && usesCloud(prefs.polish, prefs.polishCloud, id) },
        RoutePurpose.TRANSLATE.takeIf { usesCloud(prefs.translate, prefs.translateCloud, id) },
    )

    private fun usesCloud(route: LlmRoute, fallback: String?, id: String): Boolean = when (route) {
        LlmRoute.Auto -> fallback == id
        LlmRoute.Lan -> false
        is LlmRoute.Cloud -> route.id == id
    }

    /** The cloud service a text purpose would use (for the exported file), or null. */
    fun cloudServiceOf(route: LlmRoute, fallback: String?): String? = when (route) {
        LlmRoute.Auto -> fallback
        LlmRoute.Lan -> null
        is LlmRoute.Cloud -> route.id
    }

    /**
     * An imported file names a cloud service per purpose: it becomes that purpose's cloud service;
     * a purpose forced to another cloud service follows it. "Auto" / "LAN" stay as they are.
     */
    fun applyImport(prefs: RoutePrefs, preview: ConfigFilePreview) {
        preview.asrService?.let { prefs.asrCloud = it }
        preview.polishService?.let { id ->
            prefs.polishCloud = id
            if (prefs.polish is LlmRoute.Cloud) prefs.polish = LlmRoute.Cloud(id)
        }
        preview.translateService?.let { id ->
            prefs.translateCloud = id
            if (prefs.translate is LlmRoute.Cloud) prefs.translate = LlmRoute.Cloud(id)
        }
    }

    /** True when applying [preview] would change a route. */
    fun importChangesRoutes(prefs: RoutePrefs, preview: ConfigFilePreview): Boolean {
        val after = InMemoryRoutePrefs(
            prefs.migrated, prefs.asrCloud, prefs.polishOn, prefs.polish, prefs.polishCloud,
            prefs.translate, prefs.translateCloud,
        )
        applyImport(after, preview)
        return after.asrCloud != prefs.asrCloud ||
            after.polishCloud != prefs.polishCloud || after.polish != prefs.polish ||
            after.translateCloud != prefs.translateCloud || after.translate != prefs.translate
    }
}
