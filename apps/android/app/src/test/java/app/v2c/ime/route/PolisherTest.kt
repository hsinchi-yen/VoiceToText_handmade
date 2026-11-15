package app.v2c.ime.route

import app.v2c.ime.ErrorKind
import app.v2c.ime.FakeCloud
import app.v2c.ime.FakeFfi
import app.v2c.ime.ListLog
import app.v2c.ime.asr.ErrorMapping
import app.v2c.ime.asr.Finished
import app.v2c.ime.asr.RecognizeResult
import app.v2c.ime.asr.VoiceMode
import app.v2c.ime.ffi.AsrSource
import app.v2c.ime.ffi.FfiErrorCode
import app.v2c.ime.ffi.LanSite
import app.v2c.ime.ffi.V2cFfiException
import app.v2c.ime.llmRouter
import app.v2c.ime.translate.TranslateFailure
import app.v2c.ime.translate.TranslateResult
import app.v2c.ime.translate.Translator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Polish after recognition and the translation route (plan section 8.2). */
class PolisherTest {
    private val ffi = FakeFfi()
    private val log = ListLog()
    private val routes = InMemoryRoutePrefs(polishOn = true, polishCloud = "cloud-claude", translateCloud = "cloud-claude")
    private val cloud = FakeCloud(llmIds = setOf("cloud-claude", "cloud-gemini"))

    private fun polisher(lan: LanSite, c: FakeCloud = cloud) = Polisher(ffi, routes, llmRouter(lan, c, routes, ffi), log)
    private fun translator(lan: LanSite, c: FakeCloud = cloud) = Translator(ffi, llmRouter(lan, c, routes, ffi), log)

    // ---- polish ----

    @Test
    fun polishIsOffByDefaultAndThenLeavesTheTextAlone() {
        assertFalse(InMemoryRoutePrefs().polishOn)
        routes.polishOn = false
        assertEquals("嗯，你好", polisher(LanSite.TN).polish("嗯，你好"))
        assertTrue(ffi.polishCalls.isEmpty())
    }

    @Test
    fun autoPolishUsesTheLanQwenThenTheCloudService() {
        assertEquals("polished:你好", polisher(LanSite.TN).polish("你好"))
        assertEquals("tn-qwen", ffi.polishCalls.last().second)
        polisher(LanSite.UNREACHABLE).polish("你好")
        assertEquals("cloud-claude", ffi.polishCalls.last().second)
    }

    @Test
    fun aChosenCloudServicePolishesAlsoOnTheCompanyLan() {
        routes.polish = LlmRoute.Cloud("cloud-gemini")
        polisher(LanSite.RD).polish("你好")
        assertEquals("cloud-gemini", ffi.polishCalls.last().second)
    }

    @Test
    fun anyFailureFallsBackToTheRuleBasedFillerRemoval() {
        ffi.polishImpl = { _, _ -> throw V2cFfiException(FfiErrorCode.TIMEOUT) }
        assertEquals("tw:你好", polisher(LanSite.TN).polish("嗯，你好"))
        ffi.polishImpl = { _, _ -> "  " }
        assertEquals("tw:你好", polisher(LanSite.TN).polish("嗯，你好"))
        assertTrue(log.lines.any { it.contains("polish failed") && it.contains("code=TIMEOUT") && it.contains("fallback=rules") })
    }

    @Test
    fun noUsableServiceAlsoFallsBackWithoutACall() {
        routes.polish = LlmRoute.Lan
        assertEquals("tw:你好", polisher(LanSite.UNREACHABLE).polish("嗯，你好"))
        routes.polish = LlmRoute.Cloud("cloud-claude")
        assertEquals("tw:你好", polisher(LanSite.TN, FakeCloud(llmIds = setOf("cloud-claude"), network = false)).polish("嗯，你好"))
        assertTrue(ffi.polishCalls.isEmpty())
    }

    @Test
    fun aBrokenRuleStepKeepsTheSentence() {
        ffi.polishImpl = { _, _ -> throw V2cFfiException(FfiErrorCode.UNREACHABLE) }
        ffi.stripImpl = { throw V2cFfiException(FfiErrorCode.INTERNAL) }
        assertEquals("嗯，你好", polisher(LanSite.TN).polish("嗯，你好"))
    }

    @Test
    fun polishLogsNoText() {
        ffi.polishImpl = { _, _ -> "SECRET-POLISHED" }
        polisher(LanSite.UNREACHABLE).polish("機密內容")
        ffi.polishImpl = { _, _ -> throw V2cFfiException(FfiErrorCode.SERVER) }
        polisher(LanSite.UNREACHABLE).polish("機密內容")
        assertTrue(log.lines.isNotEmpty())
        assertTrue(log.lines.none { it.contains("機密") || it.contains("SECRET") })
        assertTrue(log.lines.any { it.contains("cloud=Claude") && it.contains("in=4") })
    }

    @Test
    fun dictationIsPolishedButTheTranslateKeyIsNot() {
        val text = RecognizeResult.Text("你好", AsrSource.LAN_TEA, false)
        val p = polisher(LanSite.TN)
        val t = translator(LanSite.TN)
        assertEquals(Finished.Commit("polished:你好"), ErrorMapping.finish(text, VoiceMode.DICTATE, t, p))
        assertEquals(Finished.Commit("en:你好"), ErrorMapping.finish(text, VoiceMode.TRANSLATE, t, p))
        assertEquals(1, ffi.polishCalls.size)
    }

    // ---- translation route ----

    @Test
    fun autoTranslationUsesTheLanQwenThenTheRoutesCloudService() {
        assertEquals(TranslateResult.Text("en:你好"), translator(LanSite.TN).translate("你好"))
        assertEquals("tn-qwen", ffi.translateCalls.last().second)
        translator(LanSite.UNREACHABLE).translate("你好")
        assertEquals("cloud-claude", ffi.translateCalls.last().second)
        routes.translateCloud = null
        assertEquals(TranslateResult.Failure(TranslateFailure.NEEDS_LAN), translator(LanSite.UNREACHABLE).translate("你好"))
    }

    @Test
    fun aChosenCloudServiceTranslatesOnTheCompanyLanToo() {
        routes.translate = LlmRoute.Cloud("cloud-gemini")
        translator(LanSite.TN).translate("你好")
        assertEquals("cloud-gemini", ffi.translateCalls.last().second)
        assertTrue(translator(LanSite.TN).keyState().enabled)
        // Not ready: the reason is shown, the LAN Qwen is not used instead.
        val before = ffi.translateCalls.size
        val offline = FakeCloud(llmIds = setOf("cloud-gemini"), network = false)
        assertEquals(TranslateResult.Failure(TranslateFailure.CLOUD_NOT_READY), translator(LanSite.TN, offline).translate("你好"))
        assertFalse(translator(LanSite.TN, offline).keyState().enabled)
        assertEquals(before, ffi.translateCalls.size)
    }

    @Test
    fun lanOnlyTranslationNeedsTheCompanyLan() {
        routes.translate = LlmRoute.Lan
        assertEquals(TranslateResult.Failure(TranslateFailure.LAN_ONLY), translator(LanSite.UNREACHABLE).translate("你好"))
        assertFalse(translator(LanSite.UNREACHABLE).keyState().enabled)
        assertTrue(translator(LanSite.RD).keyState().enabled)
        // The key press shows the reason before recording starts.
        assertEquals(TranslateFailure.LAN_ONLY, translator(LanSite.UNREACHABLE).unavailable())
        assertEquals(ErrorKind.TRANSLATE_LAN_ONLY, ErrorMapping.forTranslate(TranslateFailure.LAN_ONLY))
        assertEquals(null, translator(LanSite.RD).unavailable())
        assertTrue(ffi.translateCalls.isEmpty())
    }

    @Test
    fun forcedTranslateReasonsReachTheKeyboard() {
        val text = RecognizeResult.Text("你好", AsrSource.LAN_TEA, false)
        routes.translate = LlmRoute.Lan
        assertEquals(
            Finished.Error(ErrorKind.TRANSLATE_LAN_ONLY),
            ErrorMapping.finish(text, VoiceMode.TRANSLATE, translator(LanSite.UNREACHABLE)),
        )
        routes.translate = LlmRoute.Cloud("cloud-openai") // not configured
        assertEquals(
            Finished.Error(ErrorKind.TRANSLATE_CLOUD_NOT_READY),
            ErrorMapping.finish(text, VoiceMode.TRANSLATE, translator(LanSite.TN)),
        )
    }
}
