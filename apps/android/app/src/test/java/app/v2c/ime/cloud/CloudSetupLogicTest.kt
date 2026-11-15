package app.v2c.ime.cloud

import app.v2c.ime.FakeCipher
import app.v2c.ime.FakeFfi
import app.v2c.ime.R
import app.v2c.ime.ffi.CloudTestResult
import app.v2c.ime.ffi.CloudUse
import app.v2c.ime.ffi.FfiErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSetupLogicTest {
    private val gemini = CloudServiceSettings.suggested(CloudKind.GEMINI)

    @Test
    fun suggestedModelsAndKeyPagesMatchTheDesktop() {
        assertEquals("gemini-3.6-flash", CloudKind.GEMINI.suggestedAsrModel)
        assertEquals("gpt-transcribe", CloudKind.OPENAI.suggestedAsrModel)
        assertEquals("claude-haiku-5-5", CloudKind.CLAUDE.suggestedModel)
        assertEquals("https://aistudio.google.com/apikey", CloudKind.GEMINI.keyPageUrl)
        assertEquals("https://platform.openai.com/api-keys", CloudKind.OPENAI.keyPageUrl)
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
        val results = CloudSetupLogic.testDraft(ffi, gemini, " typed-key ", CloudSnapshot.EMPTY)
        assertEquals(listOf(CloudUse.ASR, CloudUse.TRANSLATE), results.map { it.use })
        assertEquals(FfiErrorCode.UNAUTHORIZED, results[0].error)
        assertEquals(250L, results[1].latencyMs)
        assertEquals("typed-key", ffi.cloudSets.single().second["cloud-gemini"])
        // Claude has no speech recognition: only the text model is tested.
        val claude = CloudSetupLogic.testDraft(FakeFfi(), CloudServiceSettings.suggested(CloudKind.CLAUDE), "k", CloudSnapshot.EMPTY)
        assertEquals(listOf(CloudUse.TRANSLATE), claude.map { it.use })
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
        val results = CloudSetupLogic.testDraft(ffi, gemini, "k", CloudSnapshot.EMPTY)
        assertTrue(results.all { it.error == FfiErrorCode.CONFIG })
    }
}
