package app.v2c.ime.cloud

import app.v2c.ime.FakeCipher
import app.v2c.ime.FakeFfi
import app.v2c.ime.R
import app.v2c.ime.ffi.CloudServiceConfig
import app.v2c.ime.ffi.CloudUse
import app.v2c.ime.ffi.ConfigFilePreview
import app.v2c.ime.ffi.ImportStatus
import app.v2c.ime.ffi.ImportedService
import app.v2c.ime.route.InMemoryRoutePrefs
import app.v2c.ime.route.LlmRoute
import java.io.ByteArrayInputStream
import java.util.Calendar
import java.util.GregorianCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigFileIoTest {
    private val settings = InMemoryKeyValueStore()
    private val keys = InMemoryKeyValueStore()
    private val repo = CloudRepository(settings, CloudKeyVault(keys, FakeCipher()))
    private val routes = InMemoryRoutePrefs()

    private fun imported(
        kind: CloudKind,
        status: ImportStatus,
        uses: List<CloudUse> = emptyList(),
        baseUrl: String? = null,
        needsKey: Boolean = true,
        dropOldKey: Boolean = false,
        model: String = kind.suggestedModel,
    ) = ImportedService(
        sourceId = "file-${kind.name.lowercase()}",
        config = CloudServiceConfig(
            id = kind.serviceId,
            provider = kind.provider,
            model = model,
            asrModel = kind.suggestedAsrModel.ifEmpty { null },
            baseUrl = baseUrl,
            uses = uses,
        ),
        status = status,
        needsKey = needsKey,
        dropOldKey = dropOldKey,
    )

    private fun preview(
        vararg s: ImportedService,
        asr: String? = null,
        translate: String? = null,
        polish: String? = null,
    ) = ConfigFilePreview(null, null, null, null, s.toList(), emptyList(), asr, translate, emptyList(), polish)

    private fun saved(kind: CloudKind, key: String? = null) {
        repo.save(CloudServiceSettings.suggested(kind), key)
    }

    @Test
    fun newServicesAreAddedWithTheirRoutesAndTypedKeys() {
        val p = preview(
            imported(CloudKind.GEMINI, ImportStatus.ADDED, listOf(CloudUse.ASR)),
            imported(CloudKind.CLAUDE, ImportStatus.ADDED, listOf(CloudUse.TRANSLATE, CloudUse.POLISH)),
            asr = "cloud-gemini",
            translate = "cloud-claude",
            polish = "cloud-claude",
        )
        val r = ConfigFileIo.apply(repo, routes, p, mapOf("cloud-gemini" to " AIzaTYPED1234 "))
        assertEquals(ApplyResult(2, emptyList()), r)
        assertEquals("cloud-gemini", routes.asrCloud)
        assertEquals("cloud-claude", routes.translateCloud)
        assertEquals("cloud-claude", routes.polishCloud)
        assertEquals("1234", repo.lastFour(CloudKind.GEMINI))
        assertFalse("no key was typed for Claude", repo.hasKey(CloudKind.CLAUDE))
    }

    @Test
    fun theFileRouteReplacesTheCloudServiceButKeepsAutoAndLan() {
        saved(CloudKind.OPENAI, key = "OLD-OPENAI-0001")
        routes.asrCloud = "cloud-openai"
        routes.translate = LlmRoute.Lan
        routes.translateCloud = "cloud-openai"
        routes.polish = LlmRoute.Cloud("cloud-openai")
        val p = preview(
            imported(CloudKind.GEMINI, ImportStatus.ADDED),
            asr = "cloud-gemini",
            translate = "cloud-gemini",
            polish = "cloud-gemini",
        )
        ConfigFileIo.apply(repo, routes, p, emptyMap())
        assertEquals("cloud-gemini", routes.asrCloud)
        assertEquals(LlmRoute.Lan, routes.translate) // the mode stays
        assertEquals("cloud-gemini", routes.translateCloud)
        assertEquals(LlmRoute.Cloud("cloud-gemini"), routes.polish) // a forced cloud follows the file
        assertEquals("0001", repo.lastFour(CloudKind.OPENAI))
    }

    @Test
    fun aRouteToAServiceThatCouldNotBeSavedIsNotApplied() {
        val broken = CloudRepository(
            InMemoryKeyValueStore(),
            CloudKeyVault(InMemoryKeyValueStore(), FakeCipher(throwing = true)),
        )
        val p = preview(imported(CloudKind.GEMINI, ImportStatus.ADDED), asr = "cloud-gemini")
        val r = ConfigFileIo.apply(broken, routes, p, mapOf("cloud-gemini" to "KEY"))
        assertEquals(ApplyResult(0, listOf(CloudKind.GEMINI)), r)
        assertTrue(broken.services().isEmpty())
        assertNull(routes.asrCloud)
    }

    @Test
    fun aNewServiceAlsoFillsPurposesWithoutACloudService() {
        routes.asrCloud = "cloud-openai"
        saved(CloudKind.OPENAI, key = "k")
        ConfigFileIo.apply(repo, routes, preview(imported(CloudKind.CLAUDE, ImportStatus.ADDED)), emptyMap())
        assertEquals("cloud-openai", routes.asrCloud)
        assertEquals("cloud-claude", routes.translateCloud)
        assertEquals("cloud-claude", routes.polishCloud)
    }

    @Test
    fun existingRoutesStayWhenTheFileSaysNothingAboutThem() {
        saved(CloudKind.GEMINI, key = "KEY-GEM-7777")
        routes.asrCloud = "cloud-gemini"
        routes.translateCloud = "cloud-gemini"
        val p = preview(imported(CloudKind.GEMINI, ImportStatus.UPDATED, model = "gemini-other", needsKey = false))
        ConfigFileIo.apply(repo, routes, p, emptyMap())
        assertEquals("gemini-other", repo.service(CloudKind.GEMINI)!!.model)
        assertEquals("cloud-gemini", routes.asrCloud)
        assertEquals("cloud-gemini", routes.translateCloud)
        assertEquals("7777", repo.lastFour(CloudKind.GEMINI))
    }

    @Test
    fun aChangedEndpointDropsTheOldKeyEvenWhenNoNewKeyIsTyped() {
        repo.save(CloudServiceSettings.suggested(CloudKind.CUSTOM).copy(model = "m"), "OLD-KEY-5555")
        val p = preview(
            imported(CloudKind.CUSTOM, ImportStatus.UPDATED, baseUrl = "https://new.example.com/v1", dropOldKey = true, model = "m"),
        )
        ConfigFileIo.apply(repo, routes, p, emptyMap())
        assertFalse(repo.hasKey(CloudKind.CUSTOM))
        assertEquals("https://new.example.com/v1", repo.service(CloudKind.CUSTOM)!!.baseUrl)
        assertTrue("old key must not survive in storage", keys.map.isEmpty())
    }

    @Test
    fun aChangedEndpointWithATypedKeyStoresTheNewKey() {
        repo.save(CloudServiceSettings.suggested(CloudKind.CUSTOM).copy(model = "m"), "OLD-KEY-5555")
        val p = preview(
            imported(CloudKind.CUSTOM, ImportStatus.UPDATED, baseUrl = "https://new.example.com/v1", dropOldKey = true, model = "m"),
        )
        ConfigFileIo.apply(repo, routes, p, mapOf("cloud-custom" to "NEW-KEY-9999"))
        assertEquals("9999", repo.lastFour(CloudKind.CUSTOM))
    }

    @Test
    fun servicesNotInTheFileAndTheirKeysAreUntouched() {
        saved(CloudKind.CLAUDE, key = "CLAUDE-KEY-4242")
        routes.translateCloud = "cloud-claude"
        ConfigFileIo.apply(repo, routes, preview(imported(CloudKind.GEMINI, ImportStatus.ADDED), asr = "cloud-gemini"), emptyMap())
        assertEquals("cloud-claude", routes.translateCloud)
        assertEquals("4242", repo.lastFour(CloudKind.CLAUDE))
    }

    @Test
    fun anUnchangedServiceWithNothingNewIsNotRewritten() {
        saved(CloudKind.GEMINI, key = "KEY-GEM-7777")
        routes.asrCloud = "cloud-gemini"
        val p = preview(imported(CloudKind.GEMINI, ImportStatus.UNCHANGED, needsKey = false), asr = "cloud-gemini")
        assertFalse(ConfigFileIo.hasChanges(repo, routes, p))
        assertEquals(ApplyResult(0, emptyList()), ConfigFileIo.apply(repo, routes, p, emptyMap()))
        // A new route is a change.
        val q = preview(imported(CloudKind.GEMINI, ImportStatus.UNCHANGED, needsKey = false), polish = "cloud-gemini")
        assertTrue(ConfigFileIo.hasChanges(repo, routes, q))
    }

    @Test
    fun previewHandsTheCurrentServicesAndOnlyKeyIdsToRust() {
        saved(CloudKind.GEMINI, key = "AIzaSECRETKEY1234")
        val ffi = FakeFfi()
        ConfigFileIo.preview(ffi, repo, "toml text")
        val (text, current, storedKeys) = ffi.parseCalls.single()
        assertEquals("toml text", text)
        assertEquals(listOf("cloud-gemini"), current.map { it.id })
        assertEquals(listOf("cloud-gemini"), storedKeys)
        assertFalse(current.toString().contains("SECRETKEY"))
    }

    @Test
    fun exportWritesEachPurposesCloudServiceAndNeverTouchesKeyMaterial() {
        saved(CloudKind.GEMINI, key = "AIzaSECRETKEY1234")
        saved(CloudKind.CLAUDE, key = "CLAUDE-SECRETKEY-77")
        routes.asrCloud = "cloud-gemini"
        routes.translateCloud = "cloud-claude"
        routes.polish = LlmRoute.Cloud("cloud-gemini")
        val ffi = FakeFfi()
        val out = ConfigFileIo.export(ffi, repo, routes)
        val call = ffi.exportCalls.single()
        assertEquals("cloud-gemini", call[1])
        assertEquals("cloud-claude", call[2])
        assertEquals("cloud-gemini", call[3])
        assertEquals(listOf("cloud-gemini", "cloud-claude"), call[4])
        assertFalse(call.toString().contains("SECRETKEY"))
        assertFalse(out.text.contains("SECRETKEY"))
    }

    @Test
    fun exportLeavesLanAndMissingServicesOut() {
        saved(CloudKind.GEMINI)
        routes.translate = LlmRoute.Lan
        routes.translateCloud = "cloud-gemini"
        routes.asrCloud = "cloud-openai" // not configured
        val ffi = FakeFfi()
        ConfigFileIo.export(ffi, repo, routes)
        val call = ffi.exportCalls.single()
        assertNull(call[1])
        assertNull(call[2])
        assertNull(call[3])
        assertEquals(emptyList<String>(), call[4])
    }

    @Test
    fun filesOverTheLimitAreRefusedWithoutReadingThemAll() {
        val ok = ByteArray(ConfigFileIo.MAX_BYTES) { 'a'.code.toByte() }
        assertEquals(ConfigFileIo.MAX_BYTES, ConfigFileIo.readLimited(ByteArrayInputStream(ok))!!.length)
        assertNull(ConfigFileIo.readLimited(ByteArrayInputStream(ByteArray(ConfigFileIo.MAX_BYTES + 1))))
        assertEquals("你好", ConfigFileIo.readLimited(ByteArrayInputStream("你好".toByteArray())))
    }

    @Test
    fun defaultFileNameUsesTheDate() {
        assertEquals("v2c-config-20261113.toml", ConfigFileIo.defaultFileName(GregorianCalendar(2026, Calendar.NOVEMBER, 13)))
        assertEquals("v2c-config-20260105.toml", ConfigFileIo.defaultFileName(GregorianCalendar(2026, Calendar.JANUARY, 5)))
    }

    @Test
    fun errorsAndIgnoredPartsHaveFriendlyMessages() {
        assertEquals(R.string.cfg_err_too_new, ConfigFileIo.errorMessage("format_too_new"))
        assertEquals(R.string.cfg_err_other, ConfigFileIo.errorMessage("anything_else"))
        assertEquals(R.string.cfg_ignored_vocab, ConfigFileIo.ignoredLabel("vocabulary"))
        assertEquals(R.string.cfg_ignored_route_skipped, ConfigFileIo.ignoredLabel("route.polish"))
        assertNull(ConfigFileIo.ignoredLabel("hotkey"))
    }

    @Test
    fun aDroppedKeyGetsAKeyFieldEvenWhenTheFileDoesNotListIt() {
        val p = preview(
            imported(CloudKind.CUSTOM, ImportStatus.UPDATED, needsKey = false, dropOldKey = true, baseUrl = "https://x.example.com/v1"),
            imported(CloudKind.GEMINI, ImportStatus.ADDED, needsKey = false),
        )
        assertEquals(listOf("cloud-custom"), ConfigFileIo.needingKeys(p).map { it.config.id })
    }
}
