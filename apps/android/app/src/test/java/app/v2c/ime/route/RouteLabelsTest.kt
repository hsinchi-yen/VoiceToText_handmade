package app.v2c.ime.route

import app.v2c.ime.cloud.CloudKind
import app.v2c.ime.cloud.CloudServiceSettings
import app.v2c.ime.ffi.AsrHint
import app.v2c.ime.ffi.AsrPick
import app.v2c.ime.ffi.AsrPlan
import app.v2c.ime.ffi.AsrSource
import app.v2c.ime.ffi.LanSite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteLabelsTest {
    private val services = listOf(
        CloudServiceSettings.suggested(CloudKind.GEMINI),
        CloudServiceSettings.suggested(CloudKind.CLAUDE),
    )
    private val label = { id: String -> if (id == "cloud-claude") "Claude" else null }

    @Test
    fun recognitionOptionsListOnlyServicesThatCanRecognise() {
        val labels = RouteLabels.asrOptions(services).map { it.label }
        assertEquals(
            listOf("自動（區網 → 雲端 → 手機）", "區網 TEA", "區網 Breeze", "雲端：Gemini", "系統辨識", "本機模型"),
            labels,
        )
        val opts = RouteLabels.asrOptions(services)
        assertEquals("雲端：Gemini", RouteLabels.labelOf(opts, RouteLabels.asrChoice(AsrPick.CLOUD, "cloud-gemini")))
        assertEquals("區網 TEA", RouteLabels.labelOf(opts, RouteLabels.asrChoice(AsrPick.TEA, "cloud-gemini")))
    }

    @Test
    fun textOptionsAndFallbacks() {
        assertEquals(
            listOf("自動（先用公司區網 Qwen）", "區網 Qwen", "雲端：Gemini", "雲端：Claude"),
            RouteLabels.llmOptions(services).map { it.label },
        )
        assertEquals(listOf("Gemini", "Claude", "不改用"), RouteLabels.fallbackOptions(services, RoutePurpose.TRANSLATE).map { it.label })
        assertEquals(listOf("Gemini", "不改用"), RouteLabels.fallbackOptions(services, RoutePurpose.ASR).map { it.label })
        assertEquals(listOf("不改用"), RouteLabels.fallbackOptions(emptyList(), RoutePurpose.POLISH).map { it.label })
        assertEquals("不改用", RouteLabels.labelOf(RouteLabels.fallbackOptions(services, RoutePurpose.POLISH), null))
    }

    @Test
    fun runtimeStatusSaysWhatServesEachPurposeNow() {
        val lan = AsrPlan(AsrSource.LAN_TEA, AsrSource.NONE, true, AsrHint.NONE)
        assertEquals(StatusLine("區網 TEA（TN）"), RouteLabels.asrStatus(lan, LanSite.TN, null))
        val cloud = AsrPlan(AsrSource.CLOUD, AsrSource.NONE, true, AsrHint.NONE)
        assertEquals(StatusLine("Gemini"), RouteLabels.asrStatus(cloud, LanSite.UNREACHABLE, "Gemini"))
        val none = AsrPlan(AsrSource.NONE, AsrSource.NONE, false, AsrHint.LAN_UNREACHABLE)
        assertTrue(RouteLabels.asrStatus(none, LanSite.UNREACHABLE, null).warn)

        assertEquals(StatusLine("關閉"), RouteLabels.polishStatus(false, LlmTarget.Lan("tn-qwen", LanSite.TN), label))
        assertEquals(StatusLine("區網 Qwen（RD）"), RouteLabels.polishStatus(true, LlmTarget.Lan("rd-qwen", LanSite.RD), label))
        assertEquals(StatusLine("Claude"), RouteLabels.polishStatus(true, LlmTarget.Cloud("cloud-claude"), label))
        assertEquals(StatusLine("規則式去贅字"), RouteLabels.polishStatus(true, LlmTarget.None(Unavailable.NEEDS_LAN), label))

        assertEquals(StatusLine("Claude"), RouteLabels.translateStatus(LlmTarget.Cloud("cloud-claude"), label))
        val off = RouteLabels.translateStatus(LlmTarget.None(Unavailable.LAN_ONLY), label)
        assertTrue(off.warn)
        assertTrue(off.text.contains("區網 Qwen"))
    }

    @Test
    fun purposesAreJoinedLikeTheDesktop() {
        assertEquals("語音辨識、中翻英", RouteLabels.purposes(listOf(RoutePurpose.ASR, RoutePurpose.TRANSLATE)))
    }
}
