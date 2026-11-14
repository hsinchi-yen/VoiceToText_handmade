package app.v2c.ime.asr

import app.v2c.ime.ffi.AsrHint
import app.v2c.ime.ffi.AsrPick
import app.v2c.ime.ffi.AsrPlan
import app.v2c.ime.ffi.AsrSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceMenuTest {

    private fun plan(p: AsrSource) = AsrPlan(p, AsrSource.NONE, false, AsrHint.NONE)

    @Test
    fun menuListsAutoTeaBreezeSystemLocalInOrder() {
        assertEquals(
            listOf(AsrPick.AUTO, AsrPick.TEA, AsrPick.BREEZE, AsrPick.SYSTEM, AsrPick.LOCAL),
            SourceMenuState.items,
        )
    }

    @Test
    fun startsFromTheStoredPickWithTheMenuClosed() {
        val s = SourceMenuState.load(InMemorySourcePrefs(pick = AsrPick.BREEZE))
        assertEquals(AsrPick.BREEZE, s.pick)
        assertFalse(s.menuOpen)
    }

    @Test
    fun longPressOpensAndDismissCloses() {
        val s = SourceMenuState().openMenu()
        assertTrue(s.menuOpen)
        assertFalse(s.dismiss().menuOpen)
    }

    @Test
    fun selectingStoresThePickAndClosesTheMenu() {
        val prefs = InMemorySourcePrefs()
        val (s, effect) = SourceMenuState().openMenu().select(AsrPick.TEA, prefs, localModelReady = false)
        assertEquals(AsrPick.TEA, s.pick)
        assertFalse(s.menuOpen)
        assertEquals(AsrPick.TEA, prefs.pick)
        assertEquals(SelectEffect.NONE, effect)
    }

    @Test
    fun selectionSurvivesAKeyboardRestart() {
        val prefs = InMemorySourcePrefs()
        SourceMenuState().select(AsrPick.SYSTEM, prefs, true)
        assertEquals(AsrPick.SYSTEM, SourceMenuState.load(prefs).pick)
    }

    @Test
    fun firstSwitchToUndownloadedLocalModelAsksToDownload() {
        val prefs = InMemorySourcePrefs()
        val (_, effect) = SourceMenuState().select(AsrPick.LOCAL, prefs, localModelReady = false)
        assertEquals(SelectEffect.SHOW_LOCAL_PROMPT, effect)
    }

    @Test
    fun noDownloadQuestionWhenAlreadyAskedOrAlreadyDownloaded() {
        val asked = InMemorySourcePrefs(localPromptAsked = true)
        assertEquals(SelectEffect.NONE, SourceMenuState().select(AsrPick.LOCAL, asked, false).second)
        val ready = InMemorySourcePrefs()
        assertEquals(SelectEffect.NONE, SourceMenuState().select(AsrPick.LOCAL, ready, true).second)
    }

    @Test
    fun otherPicksNeverAskToDownload() {
        val prefs = InMemorySourcePrefs()
        for (p in listOf(AsrPick.AUTO, AsrPick.TEA, AsrPick.BREEZE, AsrPick.SYSTEM)) {
            assertEquals(SelectEffect.NONE, SourceMenuState().select(p, prefs, false).second)
        }
    }

    @Test
    fun unknownStoredValueMeansAuto() {
        assertEquals(AsrPick.AUTO, SourceMenuState.parsePick(null))
        assertEquals(AsrPick.AUTO, SourceMenuState.parsePick("nonsense"))
        assertEquals(AsrPick.LOCAL, SourceMenuState.parsePick("LOCAL"))
    }

    @Test
    fun chipShowsTheForcedSourceEvenWhenUnavailable() {
        val none = AsrPlan(AsrSource.NONE, AsrSource.NONE, false, AsrHint.LAN_UNREACHABLE)
        assertEquals(SourceLabel.TEA, SourceMenuState.chipLabel(AsrPick.TEA, none))
        assertEquals(SourceLabel.LOCAL, SourceMenuState.chipLabel(AsrPick.LOCAL, null))
    }

    @Test
    fun chipInAutoFollowsThePlan() {
        assertEquals(SourceLabel.TEA, SourceMenuState.chipLabel(AsrPick.AUTO, plan(AsrSource.LAN_TEA)))
        assertEquals(SourceLabel.SYSTEM, SourceMenuState.chipLabel(AsrPick.AUTO, plan(AsrSource.SYSTEM)))
        assertEquals(SourceLabel.LOCAL, SourceMenuState.chipLabel(AsrPick.AUTO, plan(AsrSource.LOCAL)))
        assertEquals(SourceLabel.NONE, SourceMenuState.chipLabel(AsrPick.AUTO, plan(AsrSource.NONE)))
        assertEquals(SourceLabel.AUTO, SourceMenuState.chipLabel(AsrPick.AUTO, null))
    }
    // ---- Sources shown in the keyboard menu (setup page checkboxes) ----------------------------

    private val all = AsrPick.entries.toSet()

    @Test
    fun visibleItemsFollowTheCheckboxesInMenuOrder() {
        val enabled = setOf(AsrPick.LOCAL, AsrPick.AUTO, AsrPick.TEA)
        assertEquals(
            listOf(AsrPick.AUTO, AsrPick.TEA, AsrPick.LOCAL),
            SourceMenuState.visibleItems(cloudConfigured = false, enabled = enabled),
        )
        assertEquals(SourceMenuState.itemsFor(true), SourceMenuState.visibleItems(true, all))
    }

    @Test
    fun cloudIsOnlyVisibleWhenConfigured() {
        val enabled = setOf(AsrPick.CLOUD, AsrPick.SYSTEM)
        assertEquals(listOf(AsrPick.SYSTEM), SourceMenuState.visibleItems(false, enabled))
        assertEquals(listOf(AsrPick.CLOUD, AsrPick.SYSTEM), SourceMenuState.visibleItems(true, enabled))
    }

    @Test
    fun visibleItemsAreNeverEmpty() {
        assertEquals(listOf(AsrPick.AUTO), SourceMenuState.visibleItems(false, setOf(AsrPick.CLOUD)))
        assertEquals(listOf(AsrPick.AUTO), SourceMenuState.visibleItems(false, emptySet()))
    }

    @Test
    fun theLastVisibleSourceCannotBeUnchecked() {
        val one = setOf(AsrPick.TEA)
        assertEquals(one, SourceMenuState.toggleEnabled(one, AsrPick.TEA, on = false, cloudConfigured = false))
        // Cloud that is not configured does not count as a remaining visible source.
        val withCloud = setOf(AsrPick.TEA, AsrPick.CLOUD)
        assertEquals(withCloud, SourceMenuState.toggleEnabled(withCloud, AsrPick.TEA, false, cloudConfigured = false))
        assertEquals(setOf(AsrPick.CLOUD), SourceMenuState.toggleEnabled(withCloud, AsrPick.TEA, false, cloudConfigured = true))
        assertEquals(setOf(AsrPick.TEA, AsrPick.LOCAL), SourceMenuState.toggleEnabled(one, AsrPick.LOCAL, true, false))
    }

    @Test
    fun uncheckingTheCurrentPickFallsBackToAuto() {
        val prefs = InMemorySourcePrefs(pick = AsrPick.BREEZE)
        val stored = SourceMenuState.setEnabled(prefs, AsrPick.BREEZE, on = false, cloudConfigured = false)
        assertFalse(AsrPick.BREEZE in stored)
        assertEquals(stored, prefs.enabledPicks)
        assertEquals(AsrPick.AUTO, prefs.pick)
    }

    @Test
    fun uncheckingTheCurrentPickWithoutAutoFallsBackToTheFirstListed() {
        val prefs = InMemorySourcePrefs(pick = AsrPick.LOCAL, enabledPicks = setOf(AsrPick.SYSTEM, AsrPick.LOCAL))
        SourceMenuState.setEnabled(prefs, AsrPick.LOCAL, on = false, cloudConfigured = false)
        assertEquals(AsrPick.SYSTEM, prefs.pick)
        assertEquals(setOf(AsrPick.SYSTEM), prefs.enabledPicks)
    }

    @Test
    fun uncheckingAnotherSourceKeepsThePick() {
        val prefs = InMemorySourcePrefs(pick = AsrPick.TEA)
        SourceMenuState.setEnabled(prefs, AsrPick.LOCAL, on = false, cloudConfigured = false)
        assertEquals(AsrPick.TEA, prefs.pick)
    }

    @Test
    fun aRefusedUncheckChangesNothing() {
        val prefs = InMemorySourcePrefs(pick = AsrPick.TEA, enabledPicks = setOf(AsrPick.TEA))
        SourceMenuState.setEnabled(prefs, AsrPick.TEA, on = false, cloudConfigured = false)
        assertEquals(setOf(AsrPick.TEA), prefs.enabledPicks)
        assertEquals(AsrPick.TEA, prefs.pick)
    }

    @Test
    fun fallbackPickKeepsAListedPick() {
        assertEquals(AsrPick.TEA, SourceMenuState.fallbackPick(AsrPick.TEA, false, all))
        // A cloud pick without a configured cloud service is not listed.
        assertEquals(AsrPick.AUTO, SourceMenuState.fallbackPick(AsrPick.CLOUD, false, all))
    }

    @Test
    fun storedEnabledSetDefaultsToAllAndIgnoresUnknownNames() {
        assertEquals(all, SourceMenuState.parseEnabled(null))
        assertEquals(all, SourceMenuState.parseEnabled(setOf("nonsense")))
        assertEquals(setOf(AsrPick.TEA, AsrPick.LOCAL), SourceMenuState.parseEnabled(setOf("TEA", "LOCAL", "x")))
        assertTrue(InMemorySourcePrefs().enabledPicks.containsAll(all))
    }

    @Test
    fun onlyCloudCheckedAfterCloudRemovedShowsAutoAsAKeptEntry() {
        val onlyCloud = setOf(AsrPick.CLOUD)
        // Cloud gone: the menu falls back to auto, and auto (the last visible entry) stays locked.
        assertEquals(listOf(AsrPick.AUTO), SourceMenuState.visibleItems(cloudConfigured = false, enabled = onlyCloud))
        assertEquals(onlyCloud, SourceMenuState.toggleEnabled(onlyCloud, AsrPick.AUTO, on = false, cloudConfigured = false))
        // Checking another source keeps auto checked instead of silently dropping it.
        assertEquals(
            setOf(AsrPick.CLOUD, AsrPick.AUTO, AsrPick.TEA),
            SourceMenuState.toggleEnabled(onlyCloud, AsrPick.TEA, on = true, cloudConfigured = false),
        )
    }
}
