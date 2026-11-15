package app.v2c.ime.route

import app.v2c.ime.FakeCipher
import app.v2c.ime.asr.InMemorySourcePrefs
import app.v2c.ime.cloud.CloudKeyVault
import app.v2c.ime.cloud.CloudKind
import app.v2c.ime.cloud.CloudRepository
import app.v2c.ime.cloud.CloudServiceSettings
import app.v2c.ime.cloud.InMemoryKeyValueStore
import app.v2c.ime.ffi.AsrPick
import app.v2c.ime.ffi.ConfigFilePreview
import app.v2c.ime.ffi.LanSite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteLogicTest {
    private val gemini = CloudServiceSettings.suggested(CloudKind.GEMINI)
    private val claude = CloudServiceSettings.suggested(CloudKind.CLAUDE)

    // ---- stored form ----

    @Test
    fun routesRoundTripAndUnknownValuesMeanAuto() {
        for (r in listOf(LlmRoute.Auto, LlmRoute.Lan, LlmRoute.Cloud("cloud-claude"))) {
            assertEquals(r, LlmRoute.parse(r.encode()))
        }
        assertEquals("cloud:cloud-claude", LlmRoute.Cloud("cloud-claude").encode())
        assertEquals(LlmRoute.Auto, LlmRoute.parse(null))
        assertEquals(LlmRoute.Auto, LlmRoute.parse("cloud:"))
        assertEquals(LlmRoute.Auto, LlmRoute.parse("something"))
    }

    // ---- resolving polish / translation ----

    private val ready = setOf("cloud-claude")
    private fun resolve(route: LlmRoute, fallback: String?, lanId: String?, lan: LanSite = LanSite.TN) =
        RouteLogic.resolve(route, fallback, if (lanId == null) LanSite.UNREACHABLE else lan, lanId) { it in ready }

    @Test
    fun autoUsesTheLanQwenThenTheCloudServiceThenNothing() {
        assertEquals(LlmTarget.Lan("tn-qwen", LanSite.TN), resolve(LlmRoute.Auto, "cloud-claude", "tn-qwen"))
        assertEquals(LlmTarget.Cloud("cloud-claude"), resolve(LlmRoute.Auto, "cloud-claude", null))
        assertEquals(LlmTarget.None(Unavailable.NEEDS_LAN), resolve(LlmRoute.Auto, null, null))
        // A cloud service that is not ready (offline, no key) is not used.
        assertEquals(LlmTarget.None(Unavailable.NEEDS_LAN), resolve(LlmRoute.Auto, "cloud-gemini", null))
    }

    @Test
    fun lanOnlyNeverUsesTheCloud() {
        assertEquals(LlmTarget.Lan("rd-qwen", LanSite.RD), resolve(LlmRoute.Lan, "cloud-claude", "rd-qwen", LanSite.RD))
        assertEquals(LlmTarget.None(Unavailable.LAN_ONLY), resolve(LlmRoute.Lan, "cloud-claude", null))
    }

    @Test
    fun aChosenCloudServiceIsUsedEvenOnTheCompanyLanAndNeverReplaced() {
        assertEquals(LlmTarget.Cloud("cloud-claude"), resolve(LlmRoute.Cloud("cloud-claude"), null, "tn-qwen"))
        assertEquals(
            LlmTarget.None(Unavailable.CLOUD_NOT_READY),
            resolve(LlmRoute.Cloud("cloud-gemini"), "cloud-claude", "tn-qwen"),
        )
    }

    // ---- migration from the per-service uses ----

    private val settings = InMemoryKeyValueStore()
    private val repo = CloudRepository(settings, CloudKeyVault(InMemoryKeyValueStore(), FakeCipher()))

    @Test
    fun migrationKeepsTodaysBehaviour() {
        repo.save(gemini, "k1")
        repo.save(claude, "k2")
        settings.put("GEMINI.uses", "ASR")
        settings.put("CLAUDE.uses", "TRANSLATE")
        val prefs = InMemoryRoutePrefs(migrated = false, polishOn = true)
        assertTrue(RouteLogic.ensureMigrated(prefs, repo))
        assertTrue(prefs.migrated)
        assertEquals("cloud-gemini", prefs.asrCloud)
        assertEquals(LlmRoute.Auto, prefs.translate)
        assertEquals("cloud-claude", prefs.translateCloud)
        assertFalse(prefs.polishOn)
        assertEquals(LlmRoute.Auto, prefs.polish)
        assertEquals("cloud-claude", prefs.polishCloud)
        // Only once: later changes are never overwritten.
        prefs.asrCloud = null
        assertFalse(RouteLogic.ensureMigrated(prefs, repo))
        assertNull(prefs.asrCloud)
    }

    @Test
    fun migrationWithoutUsesOrServicesLeavesNoCloudService() {
        repo.save(gemini, "k1") // saved without any use ticked
        val prefs = InMemoryRoutePrefs(migrated = false)
        RouteLogic.ensureMigrated(prefs, repo)
        assertNull(prefs.asrCloud)
        assertNull(prefs.translateCloud)
        assertNull(prefs.polishCloud)
        val empty = InMemoryRoutePrefs(migrated = false)
        RouteLogic.ensureMigrated(empty, CloudRepository(InMemoryKeyValueStore(), CloudKeyVault(InMemoryKeyValueStore(), FakeCipher())))
        assertTrue(empty.migrated)
        assertEquals(LlmRoute.Auto, empty.translate)
    }

    @Test
    fun migrationIgnoresAnAsrUseClaudeCannotDo() {
        repo.save(claude, "k")
        settings.put("CLAUDE.uses", "ASR,TRANSLATE")
        val prefs = InMemoryRoutePrefs(migrated = false)
        RouteLogic.ensureMigrated(prefs, repo)
        assertNull(prefs.asrCloud)
        assertEquals("cloud-claude", prefs.translateCloud)
    }

    // ---- new services, removed services ----

    @Test
    fun theFirstServiceBecomesTheCloudServiceOfEveryPurpose() {
        val prefs = InMemoryRoutePrefs()
        assertEquals(
            listOf(RoutePurpose.ASR, RoutePurpose.POLISH, RoutePurpose.TRANSLATE),
            RouteLogic.assignNewService(prefs, gemini),
        )
        assertEquals("cloud-gemini", prefs.asrCloud)
        // A later one only fills what is still empty; Claude cannot recognise.
        prefs.translateCloud = null
        assertEquals(listOf(RoutePurpose.TRANSLATE), RouteLogic.assignNewService(prefs, claude))
        assertEquals("cloud-gemini", prefs.asrCloud)
        assertEquals("cloud-claude", prefs.translateCloud)
        assertTrue(RouteLogic.assignNewService(prefs, claude).isEmpty())
    }

    @Test
    fun pruningDropsRoutesToRemovedServices() {
        val source = InMemorySourcePrefs(pick = AsrPick.CLOUD)
        val prefs = InMemoryRoutePrefs(
            asrCloud = "cloud-gemini",
            polish = LlmRoute.Cloud("cloud-gemini"),
            polishCloud = "cloud-gemini",
            translate = LlmRoute.Cloud("cloud-claude"),
            translateCloud = "cloud-gemini",
        )
        RouteLogic.prune(prefs, source, listOf(claude))
        assertNull(prefs.asrCloud)
        assertEquals(LlmRoute.Auto, prefs.polish)
        assertNull(prefs.polishCloud)
        assertEquals(LlmRoute.Cloud("cloud-claude"), prefs.translate)
        assertNull(prefs.translateCloud)
        assertEquals(AsrPick.AUTO, source.pick)
    }

    @Test
    fun pruningKeepsWhatStillExists() {
        val source = InMemorySourcePrefs(pick = AsrPick.CLOUD)
        val prefs = InMemoryRoutePrefs(asrCloud = "cloud-gemini", translate = LlmRoute.Cloud("cloud-gemini"))
        RouteLogic.prune(prefs, source, listOf(gemini))
        assertEquals("cloud-gemini", prefs.asrCloud)
        assertEquals(LlmRoute.Cloud("cloud-gemini"), prefs.translate)
        assertEquals(AsrPick.CLOUD, source.pick)
    }

    // ---- the recognition dropdown is the keyboard's chip ----

    @Test
    fun choosingRecognitionWritesTheKeyboardPickAndListsIt() {
        val source = InMemorySourcePrefs(enabledPicks = setOf(AsrPick.AUTO, AsrPick.TEA))
        val prefs = InMemoryRoutePrefs()
        RouteLogic.selectAsr(source, prefs, AsrPick.CLOUD, "cloud-openai")
        assertEquals(AsrPick.CLOUD, source.pick)
        assertEquals("cloud-openai", prefs.asrCloud)
        assertTrue(AsrPick.CLOUD in source.enabledPicks)
        RouteLogic.selectAsr(source, prefs, AsrPick.SYSTEM)
        assertEquals(AsrPick.SYSTEM, source.pick)
        assertEquals("cloud-openai", prefs.asrCloud) // kept for "auto"
        assertTrue(AsrPick.SYSTEM in source.enabledPicks)
        // A cloud entry without a service is ignored.
        RouteLogic.selectAsr(source, prefs, AsrPick.CLOUD, null)
        assertEquals(AsrPick.SYSTEM, source.pick)
    }

    @Test
    fun cardSummaryFollowsTheRoutes() {
        val prefs = InMemoryRoutePrefs(asrCloud = "cloud-gemini", polishCloud = "cloud-gemini", translateCloud = "cloud-claude")
        assertEquals(listOf(RoutePurpose.ASR), RouteLogic.usedFor(prefs, AsrPick.AUTO, "cloud-gemini"))
        assertEquals(listOf(RoutePurpose.TRANSLATE), RouteLogic.usedFor(prefs, AsrPick.AUTO, "cloud-claude"))
        prefs.polishOn = true
        assertEquals(listOf(RoutePurpose.ASR, RoutePurpose.POLISH), RouteLogic.usedFor(prefs, AsrPick.AUTO, "cloud-gemini"))
        // A forced LAN pick / route does not use the cloud service.
        assertEquals(listOf(RoutePurpose.POLISH), RouteLogic.usedFor(prefs, AsrPick.TEA, "cloud-gemini"))
        prefs.translate = LlmRoute.Lan
        assertTrue(RouteLogic.usedFor(prefs, AsrPick.AUTO, "cloud-claude").isEmpty())
        prefs.translate = LlmRoute.Cloud("cloud-claude")
        assertEquals(listOf(RoutePurpose.TRANSLATE), RouteLogic.usedFor(prefs, AsrPick.AUTO, "cloud-claude"))
    }

    @Test
    fun importChangesAreDetected() {
        val prefs = InMemoryRoutePrefs(asrCloud = "cloud-gemini")
        fun p(asr: String? = null, polish: String? = null) =
            ConfigFilePreview(null, null, null, null, emptyList(), emptyList(), asr, null, emptyList(), polish)
        assertFalse(RouteLogic.importChangesRoutes(prefs, p(asr = "cloud-gemini")))
        assertFalse(RouteLogic.importChangesRoutes(prefs, p()))
        assertTrue(RouteLogic.importChangesRoutes(prefs, p(asr = "cloud-openai")))
        assertTrue(RouteLogic.importChangesRoutes(prefs, p(polish = "cloud-gemini")))
        assertEquals("cloud-gemini", prefs.asrCloud) // checking changes nothing
    }

    @Test
    fun cloudServiceOfARoute() {
        assertEquals("a", RouteLogic.cloudServiceOf(LlmRoute.Auto, "a"))
        assertNull(RouteLogic.cloudServiceOf(LlmRoute.Lan, "a"))
        assertEquals("b", RouteLogic.cloudServiceOf(LlmRoute.Cloud("b"), "a"))
    }
}
