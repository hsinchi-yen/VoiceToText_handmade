package app.v2c.ime.cloud

import app.v2c.ime.FakeCipher
import app.v2c.ime.FakeFfi
import app.v2c.ime.R
import app.v2c.ime.ffi.CloudModelChoices
import app.v2c.ime.ffi.CloudTestResult
import app.v2c.ime.ffi.CloudUse
import app.v2c.ime.ffi.FfiErrorCode
import app.v2c.ime.ffi.V2cFfiException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSetupLogicTest {
    private val gemini = CloudServiceSettings.suggested(CloudKind.GEMINI)

    @Test
    fun suggestedModelsAndKeyPagesMatchTheDesktop() {
        // Speech recognition and text are suggested separately (v2c_core::route::suggested_models).
        assertEquals("gemini-3.5-flash-lite", CloudKind.GEMINI.suggestedAsrModel)
        assertEquals("gemini-3.5-flash-lite", CloudKind.GEMINI.suggestedModel)
        assertEquals("gpt-transcribe", CloudKind.OPENAI.suggestedAsrModel)
        assertEquals("gpt-6-luna", CloudKind.OPENAI.suggestedModel)
        assertEquals("grok-voice-transcribe-2.0", CloudKind.XAI.suggestedAsrModel)
        assertEquals("grok-4.3", CloudKind.XAI.suggestedModel)
        assertEquals("claude-haiku-5-5", CloudKind.CLAUDE.suggestedModel)
        assertEquals("", CloudKind.CLAUDE.suggestedAsrModel)
        assertEquals("https://aistudio.google.com/apikey", CloudKind.GEMINI.keyPageUrl)
        assertEquals("https://platform.openai.com/api-keys", CloudKind.OPENAI.keyPageUrl)
        assertEquals("https://console.x.ai/team/default/api-keys", CloudKind.XAI.keyPageUrl)
        assertEquals("https://platform.claude.com/settings/keys", CloudKind.CLAUDE.keyPageUrl)
        assertTrue(CloudKind.entries.mapNotNull { it.keyPageUrl }.all { it.startsWith("https://") })
    }

    @Test
    fun serviceIdsAreUniqueAndNeverALanId() {
        val ids = CloudKind.entries.map { it.serviceId }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.none { it.startsWith("tn-") || it.startsWith("rd-") })
    }

    @Test
    fun draftValidation() {
        assertNull(CloudSetupLogic.validate(gemini, keyAvailable = true))
        assertEquals(DraftProblem.KEY_MISSING, CloudSetupLogic.validate(gemini, keyAvailable = false))
        assertEquals(DraftProblem.MODEL_MISSING, CloudSetupLogic.validate(gemini.copy(model = " "), true))
        val claude = CloudServiceSettings.suggested(CloudKind.CLAUDE)
        assertNull(CloudSetupLogic.validate(claude, true))
    }

    @Test
    fun customEndpointNeedsAnHttpsUrlOneModelAndNoKey() {
        val custom = CloudServiceSettings.suggested(CloudKind.CUSTOM).copy(model = "m", asrModel = "w")
        assertEquals(DraftProblem.BASE_URL_INVALID, CloudSetupLogic.validate(custom, false))
        assertEquals(
            DraftProblem.BASE_URL_INVALID,
            CloudSetupLogic.validate(custom.copy(baseUrl = "http://10.0.0.5/v1"), false),
        )
        val ok = custom.copy(baseUrl = "https://example.com/v1")
        assertNull(CloudSetupLogic.validate(ok, keyAvailable = false))
        assertNull(CloudSetupLogic.validate(custom.copy(baseUrl = "http://localhost:8080/v1"), keyAvailable = false))
        // A speech-only or a text-only endpoint is fine; no model at all is not.
        assertNull(CloudSetupLogic.validate(ok.copy(model = ""), false))
        assertNull(CloudSetupLogic.validate(ok.copy(asrModel = ""), false))
        assertEquals(DraftProblem.MODEL_MISSING, CloudSetupLogic.validate(ok.copy(model = "", asrModel = ""), false))
        assertFalse(CloudSetupLogic.validCustomUrl("not a url"))
    }

    @Test
    fun errorCodesMapToReadableReasons() {
        assertEquals(R.string.cloud_test_unauthorized, CloudSetupLogic.testErrorMessage(FfiErrorCode.UNAUTHORIZED))
        assertEquals(R.string.cloud_test_rate_limited, CloudSetupLogic.testErrorMessage(FfiErrorCode.RATE_LIMITED))
        assertEquals(R.string.cloud_test_unreachable, CloudSetupLogic.testErrorMessage(FfiErrorCode.UNREACHABLE))
        assertEquals(R.string.cloud_test_unsupported, CloudSetupLogic.testErrorMessage(FfiErrorCode.UNSUPPORTED))
        assertEquals(R.string.cloud_test_other, CloudSetupLogic.testErrorMessage(FfiErrorCode.INTERNAL))
    }

    @Test
    fun testingADraftUsesTheTypedKeyAndTestsSpeechAndText() {
        val ffi = FakeFfi()
        ffi.testResult = { _, use ->
            if (use == CloudUse.ASR) CloudTestResult(0, FfiErrorCode.UNAUTHORIZED) else CloudTestResult(250, null)
        }
        val results = CloudSetupLogic.testDraft(ffi, gemini, " typed-key ", CloudSnapshot.EMPTY).results
        assertEquals(listOf(CloudUse.ASR, CloudUse.TRANSLATE), results.map { it.use })
        assertEquals(FfiErrorCode.UNAUTHORIZED, results[0].error)
        assertEquals(250L, results[1].latencyMs)
        assertEquals("typed-key", ffi.cloudSets.single().second["cloud-gemini"])
        // Claude has no speech recognition: only the text model is tested.
        val claude = CloudSetupLogic.testDraft(FakeFfi(), CloudServiceSettings.suggested(CloudKind.CLAUDE), "k", CloudSnapshot.EMPTY)
        assertEquals(listOf(CloudUse.TRANSLATE), claude.results.map { it.use })
    }

    @Test
    fun testingFallsBackToTheStoredKeyAndKeepsOtherServices() {
        val repo = CloudRepository(InMemoryKeyValueStore(), CloudKeyVault(InMemoryKeyValueStore(), FakeCipher()))
        repo.save(CloudServiceSettings.suggested(CloudKind.OPENAI), "openai-key")
        repo.save(gemini, "stored-gemini")
        val ffi = FakeFfi()
        CloudSetupLogic.testDraft(ffi, gemini, "", repo.snapshot())
        val (services, keys) = ffi.cloudSets.single()
        assertEquals(setOf("cloud-openai", "cloud-gemini"), services.map { it.id }.toSet())
        assertEquals("stored-gemini", keys["cloud-gemini"])
        assertEquals("openai-key", keys["cloud-openai"])
    }

    @Test
    fun aRejectedConfigIsReportedPerUse() {
        val ffi = FakeFfi().apply { setCloudFails = true }
        val test = CloudSetupLogic.testDraft(ffi, gemini, "k", CloudSnapshot.EMPTY)
        assertTrue(test.results.all { it.error == FfiErrorCode.CONFIG })
        assertNull(test.models)
        assertTrue(ffi.modelCalls.isEmpty())
    }

    @Test
    fun aPassingTestAlsoReadsTheModelListForThePickers() {
        val ffi = FakeFfi()
        val list = CloudModelChoices(listOf("gemini-3.1-flash-lite"), listOf("gemini-3.5-flash-lite", "gemini-3.6-flash"))
        ffi.models = { list }
        val test = CloudSetupLogic.testDraft(ffi, gemini, "k", CloudSnapshot.EMPTY)
        assertEquals(list, test.models)
        assertEquals(listOf("cloud-gemini"), ffi.modelCalls)
    }

    @Test
    fun noModelListWhenEveryUseFailedOrTheListIsUnavailable() {
        val failing = FakeFfi().apply { testResult = { _, _ -> CloudTestResult(0, FfiErrorCode.UNAUTHORIZED) } }
        assertNull(CloudSetupLogic.testDraft(failing, gemini, "k", CloudSnapshot.EMPTY).models)
        assertTrue("a rejected key is not asked again", failing.modelCalls.isEmpty())
        val noList = FakeFfi().apply { models = { throw V2cFfiException(FfiErrorCode.TIMEOUT) } }
        val test = CloudSetupLogic.testDraft(noList, gemini, "k", CloudSnapshot.EMPTY)
        assertNull(test.models)
        assertTrue(test.results.all { it.error == null })
        val empty = FakeFfi()
        assertNull(CloudSetupLogic.testDraft(empty, gemini, "k", CloudSnapshot.EMPTY).models)
    }
}
