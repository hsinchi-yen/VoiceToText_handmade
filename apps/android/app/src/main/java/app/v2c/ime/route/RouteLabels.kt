package app.v2c.ime.route

import app.v2c.ime.cloud.CloudServiceSettings
import app.v2c.ime.ffi.AsrHint
import app.v2c.ime.ffi.AsrPick
import app.v2c.ime.ffi.AsrPlan
import app.v2c.ime.ffi.AsrSource
import app.v2c.ime.ffi.LanSite

/** One entry of a settings-page dropdown. */
data class RouteOption<T>(val value: T, val label: String)

/** A choice of the recognition dropdown: a pick plus, for "cloud", the service. */
data class AsrChoice(val pick: AsrPick, val cloudId: String? = null)

/** One line of 「目前使用中」: what serves the purpose right now. [warn] = nothing usable. */
data class StatusLine(val text: String, val warn: Boolean = false)

/**
 * Texts of 「各用途由誰處理」 and 「目前使用中」 (same wording as the desktop). Pure, unit tested; the
 * Compose layer only shows them.
 */
object RouteLabels {
    const val AUTO_ASR = "自動（區網 → 雲端 → 手機）"
    const val AUTO_LLM = "自動（先用公司區網 Qwen）"
    const val LAN_QWEN = "區網 Qwen"
    const val NO_CLOUD = "不改用"
    const val RULES = "規則式去贅字"
    const val OFF = "關閉"

    fun cloud(label: String): String = "雲端：$label"

    /** Recognition dropdown: auto, LAN TEA / Breeze, every recognising cloud service, system, local. */
    fun asrOptions(services: List<CloudServiceSettings>): List<RouteOption<AsrChoice>> =
        listOf(
            RouteOption(AsrChoice(AsrPick.AUTO), AUTO_ASR),
            RouteOption(AsrChoice(AsrPick.TEA), "區網 TEA"),
            RouteOption(AsrChoice(AsrPick.BREEZE), "區網 Breeze"),
        ) + services.filter { it.hasAsr }.map { RouteOption(AsrChoice(AsrPick.CLOUD, it.id), cloud(it.kind.label)) } +
            listOf(
                RouteOption(AsrChoice(AsrPick.SYSTEM), "系統辨識"),
                RouteOption(AsrChoice(AsrPick.LOCAL), "本機模型"),
            )

    /** The current recognition choice (a cloud pick names the service of [asrCloud]). */
    fun asrChoice(pick: AsrPick, asrCloud: String?): AsrChoice =
        if (pick == AsrPick.CLOUD) AsrChoice(pick, asrCloud) else AsrChoice(pick)

    /** Polish / translation dropdown: auto, LAN Qwen, every cloud service with a text model. */
    fun llmOptions(services: List<CloudServiceSettings>): List<RouteOption<LlmRoute>> =
        listOf<RouteOption<LlmRoute>>(RouteOption(LlmRoute.Auto, AUTO_LLM), RouteOption(LlmRoute.Lan, LAN_QWEN)) +
            services.filter { it.hasLlm }.map { RouteOption<LlmRoute>(LlmRoute.Cloud(it.id), cloud(it.kind.label)) }

    /** "When the company LAN is unreachable use:" — each candidate service, plus "none". */
    fun fallbackOptions(services: List<CloudServiceSettings>, purpose: RoutePurpose): List<RouteOption<String?>> =
        services.filter { if (purpose == RoutePurpose.ASR) it.hasAsr else it.hasLlm }
            .map { RouteOption<String?>(it.id, it.kind.label) } + RouteOption<String?>(null, NO_CLOUD)

    fun <T> labelOf(options: List<RouteOption<T>>, value: T, unknown: String = "—"): String =
        options.firstOrNull { it.value == value }?.label ?: unknown

    private fun site(lan: LanSite): String = when (lan) {
        LanSite.TN -> "TN"
        LanSite.RD -> "RD"
        LanSite.UNREACHABLE -> "?"
    }

    /** Recognition now: e.g. 「區網 TEA（TN）」「Gemini」「系統辨識」, or why nothing is usable. */
    fun asrStatus(plan: AsrPlan, lan: LanSite, cloudLabel: String?): StatusLine = when (plan.primary) {
        AsrSource.LAN_TEA -> StatusLine("區網 TEA（${site(lan)}）")
        AsrSource.LAN_BREEZE -> StatusLine("區網 Breeze（${site(lan)}）")
        AsrSource.CLOUD -> StatusLine(cloudLabel ?: "雲端")
        AsrSource.SYSTEM -> StatusLine("系統辨識")
        AsrSource.LOCAL -> StatusLine("本機模型")
        AsrSource.NONE -> StatusLine("無法使用：" + hintText(plan.hint), warn = true)
    }

    private fun hintText(hint: AsrHint): String = when (hint) {
        AsrHint.LAN_UNREACHABLE -> "連不到公司區網"
        AsrHint.CLOUD_NOT_READY -> "雲端服務尚未就緒"
        AsrHint.LOCAL_MODEL_NOT_READY -> "本機模型尚未下載"
        AsrHint.SYSTEM_UNAVAILABLE -> "此裝置沒有系統辨識"
        AsrHint.NO_SOURCE_AVAILABLE, AsrHint.NONE -> "沒有可用的辨識來源"
    }

    /** Polish now: 「關閉」, the service, or 「規則式去贅字」 when no service is usable (never an error). */
    fun polishStatus(on: Boolean, target: LlmTarget, label: (String) -> String?): StatusLine = when {
        !on -> StatusLine(OFF)
        target is LlmTarget.None -> StatusLine(RULES)
        else -> llmText(target, label)
    }

    /** Translation now: the service, or why the translate key is off. */
    fun translateStatus(target: LlmTarget, label: (String) -> String?): StatusLine = when (target) {
        is LlmTarget.None -> StatusLine(
            "無法使用：" + when (target.reason) {
                Unavailable.NEEDS_LAN -> "需要公司網路或雲端服務"
                Unavailable.LAN_ONLY -> "設為區網 Qwen，但連不到公司區網"
                Unavailable.CLOUD_NOT_READY -> "指定的雲端服務尚未就緒"
            },
            warn = true,
        )
        else -> llmText(target, label)
    }

    private fun llmText(target: LlmTarget, label: (String) -> String?): StatusLine = when (target) {
        is LlmTarget.Lan -> StatusLine("$LAN_QWEN（${site(target.site)}）")
        is LlmTarget.Cloud -> StatusLine(label(target.serviceId) ?: target.serviceId)
        is LlmTarget.None -> StatusLine(RULES)
    }

    /** Card summary on the services page: 「語音辨識、中翻英」. */
    fun purposes(list: List<RoutePurpose>): String = list.joinToString("、") {
        when (it) {
            RoutePurpose.ASR -> "語音辨識"
            RoutePurpose.POLISH -> "潤飾"
            RoutePurpose.TRANSLATE -> "中翻英"
        }
    }
}
