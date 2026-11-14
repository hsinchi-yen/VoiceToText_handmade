package app.v2c.ime.asr

import app.v2c.ime.ffi.AsrPick
import app.v2c.ime.ffi.AsrPlan
import app.v2c.ime.ffi.AsrSource

/** App-private preferences (SharedPreferences in production, a fake in tests). */
interface SourcePrefs {
    var pick: AsrPick

    /** True once the "download the local model?" question has been answered (asked once). */
    var localPromptAsked: Boolean

    /** Sources the user wants listed in the keyboard's menu (setup page checkboxes). Default: all. */
    var enabledPicks: Set<AsrPick>
}

class InMemorySourcePrefs(
    override var pick: AsrPick = AsrPick.AUTO,
    override var localPromptAsked: Boolean = false,
    override var enabledPicks: Set<AsrPick> = AsrPick.entries.toSet(),
) : SourcePrefs

/** What the keyboard should do besides updating the chip after a menu choice. */
enum class SelectEffect {
    NONE,

    /** Local model chosen but not downloaded and not yet asked: show the T2.6 download prompt. */
    SHOW_LOCAL_PROMPT,
}

/** Short label shown on the chip. */
enum class SourceLabel(val text: String) {
    TEA("TEA"), BREEZE("Breeze"), CLOUD("雲端"), SYSTEM("系統"), LOCAL("本機"), NONE("無來源"), AUTO("自動")
}

/**
 * State of the recognition-source chip and its menu (opened by a tap or a long press). Immutable; the Compose layer
 * keeps one value in `mutableStateOf` and replaces it. Persists the pick through [SourcePrefs].
 */
data class SourceMenuState(
    val pick: AsrPick = AsrPick.AUTO,
    val menuOpen: Boolean = false,
) {
    fun openMenu(): SourceMenuState = copy(menuOpen = true)

    fun dismiss(): SourceMenuState = copy(menuOpen = false)

    /**
     * Applies a menu choice: closes the menu, stores it, and says whether the local-model
     * download question must be shown (first time LOCAL is chosen without a downloaded model).
     */
    fun select(
        newPick: AsrPick,
        prefs: SourcePrefs,
        localModelReady: Boolean,
    ): Pair<SourceMenuState, SelectEffect> {
        prefs.pick = newPick
        val effect = if (newPick == AsrPick.LOCAL && !localModelReady && !prefs.localPromptAsked) {
            SelectEffect.SHOW_LOCAL_PROMPT
        } else {
            SelectEffect.NONE
        }
        return copy(pick = newPick, menuOpen = false) to effect
    }

    companion object {
        /** Menu order (plan section 8.1): auto / TEA / Breeze / system / local. */
        val items: List<AsrPick> = listOf(AsrPick.AUTO, AsrPick.TEA, AsrPick.BREEZE, AsrPick.SYSTEM, AsrPick.LOCAL)

        /**
         * Menu entries to show: the cloud entry only exists once a cloud recognition service is
         * configured (plan section 8.1); otherwise exactly [items].
         */
        fun itemsFor(cloudConfigured: Boolean): List<AsrPick> =
            if (cloudConfigured) items.flatMap { if (it == AsrPick.SYSTEM) listOf(AsrPick.CLOUD, it) else listOf(it) } else items

        /**
         * Menu entries the keyboard shows: [itemsFor] filtered by the user's checkboxes. Never
         * empty: if nothing usable is left checked (e.g. only cloud, which is not configured),
         * "auto" is shown.
         */
        fun visibleItems(cloudConfigured: Boolean, enabled: Set<AsrPick>): List<AsrPick> =
            itemsFor(cloudConfigured).filter { it in enabled }.ifEmpty { listOf(AsrPick.AUTO) }

        /**
         * Checks or unchecks [pick] in the enabled set. Unchecking the last visible source is
         * refused (the set is returned unchanged): at least one stays in the menu.
         */
        fun toggleEnabled(
            enabled: Set<AsrPick>,
            pick: AsrPick,
            on: Boolean,
            cloudConfigured: Boolean,
        ): Set<AsrPick> {
            // Start from what the menu shows, so an implicit auto fallback becomes a real entry.
            val base = enabled + visibleItems(cloudConfigured, enabled)
            if (on) return base + pick
            val next = base - pick
            return if (itemsFor(cloudConfigured).none { it in next }) enabled else next
        }

        /**
         * The pick to keep once the visible list changed: the current one if still listed,
         * else "auto" if listed, else the first listed entry.
         */
        fun fallbackPick(current: AsrPick, cloudConfigured: Boolean, enabled: Set<AsrPick>): AsrPick {
            val visible = visibleItems(cloudConfigured, enabled)
            return when {
                current in visible -> current
                AsrPick.AUTO in visible -> AsrPick.AUTO
                else -> visible.first()
            }
        }

        /**
         * Applies a checkbox change to [prefs]: stores the new enabled set and, when the current
         * pick is no longer listed, the fallback pick. Returns the stored enabled set.
         */
        fun setEnabled(prefs: SourcePrefs, pick: AsrPick, on: Boolean, cloudConfigured: Boolean): Set<AsrPick> {
            val next = toggleEnabled(prefs.enabledPicks, pick, on, cloudConfigured)
            if (next != prefs.enabledPicks) prefs.enabledPicks = next
            val keep = fallbackPick(prefs.pick, cloudConfigured, next)
            if (keep != prefs.pick) prefs.pick = keep
            return next
        }

        /** Stored enabled names; unknown names are ignored, nothing stored (or nothing known) means all. */
        fun parseEnabled(names: Set<String>?): Set<AsrPick> {
            val picks = names.orEmpty().mapNotNull { n -> AsrPick.entries.firstOrNull { it.name == n } }.toSet()
            return picks.ifEmpty { AsrPick.entries.toSet() }
        }

        /** Unknown or missing stored values mean AUTO. */
        fun parsePick(name: String?): AsrPick = AsrPick.entries.firstOrNull { it.name == name } ?: AsrPick.AUTO

        fun load(prefs: SourcePrefs) = SourceMenuState(pick = prefs.pick)

        /** Compact text for the inline menu buttons. */
        fun shortLabel(pick: AsrPick): String = when (pick) {
            AsrPick.AUTO -> "自動"
            AsrPick.TEA -> "TEA"
            AsrPick.BREEZE -> "Breeze"
            AsrPick.CLOUD -> "雲端"
            AsrPick.SYSTEM -> "系統"
            AsrPick.LOCAL -> "本機"
        }

        fun menuLabel(pick: AsrPick): String = when (pick) {
            AsrPick.AUTO -> "自動"
            AsrPick.TEA -> "區網 TEA"
            AsrPick.BREEZE -> "區網 Breeze"
            AsrPick.CLOUD -> "雲端服務"
            AsrPick.SYSTEM -> "系統辨識"
            AsrPick.LOCAL -> "本機模型"
        }

        /**
         * Chip text: the source that would be used now (auto) or the forced one. A forced source
         * that cannot be used still shows its own name; the reason is shown separately.
         */
        fun chipLabel(pick: AsrPick, plan: AsrPlan?): SourceLabel = when (pick) {
            AsrPick.TEA -> SourceLabel.TEA
            AsrPick.BREEZE -> SourceLabel.BREEZE
            AsrPick.CLOUD -> SourceLabel.CLOUD
            AsrPick.SYSTEM -> SourceLabel.SYSTEM
            AsrPick.LOCAL -> SourceLabel.LOCAL
            AsrPick.AUTO -> when (plan?.primary) {
                AsrSource.LAN_TEA -> SourceLabel.TEA
                AsrSource.LAN_BREEZE -> SourceLabel.BREEZE
                AsrSource.CLOUD -> SourceLabel.CLOUD
                AsrSource.SYSTEM -> SourceLabel.SYSTEM
                AsrSource.LOCAL -> SourceLabel.LOCAL
                AsrSource.NONE -> SourceLabel.NONE
                null -> SourceLabel.AUTO
            }
        }

        /** Chip text: the cloud service's name (e.g. "Gemini") instead of the generic "雲端" when known. */
        fun chipText(pick: AsrPick, plan: AsrPlan?, cloudName: String?): String {
            val label = chipLabel(pick, plan)
            return if (label == SourceLabel.CLOUD && cloudName != null) cloudName else label.text
        }
    }
}
