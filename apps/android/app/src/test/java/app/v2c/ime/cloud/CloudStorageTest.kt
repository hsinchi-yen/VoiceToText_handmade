package app.v2c.ime.cloud

import app.v2c.ime.FakeCipher
import app.v2c.ime.ffi.CloudUse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudStorageTest {
    private val settings = InMemoryKeyValueStore()
    private val keys = InMemoryKeyValueStore()
    private val cipher = FakeCipher()
    private val repo = CloudRepository(settings, CloudKeyVault(keys, cipher))

    private val gemini = CloudServiceSettings.suggested(CloudKind.GEMINI)

    @Test
    fun theKeyIsNeverStoredInPlainText() {
        repo.save(gemini, "AIzaSECRETKEY1234")
        val everything = (settings.map.values + keys.map.values + settings.map.keys + keys.map.keys).joinToString("|")
        assertFalse(everything.contains("AIzaSECRETKEY1234"))
        assertFalse(everything.contains("SECRETKEY"))
        assertTrue(keys.map.isNotEmpty())
        // Settings hold no key material at all.
        assertTrue(settings.map.none { it.key.startsWith("key.") })
    }

    @Test
    fun theKeyRoundTripsAndOnlyTheLastFourAreShown() {
        repo.save(gemini, "  AIzaSECRETKEY1234 ")
        assertEquals("AIzaSECRETKEY1234", repo.snapshot().keysForFfi()["cloud-gemini"])
        assertEquals("1234", repo.lastFour(CloudKind.GEMINI))
        assertEquals("••••1234", CloudSetupLogic.maskedKey(repo.lastFour(CloudKind.GEMINI)))
    }

    @Test
    fun savingWithABlankKeyKeepsTheStoredKey() {
        repo.save(gemini, "KEY-ONE-9999")
        repo.save(gemini.copy(model = "gemini-other"), "")
        assertEquals("9999", repo.lastFour(CloudKind.GEMINI))
        assertEquals("gemini-other", repo.service(CloudKind.GEMINI)!!.model)
    }

    @Test
    fun anUnreadableKeyIsDroppedFromTheSnapshot() {
        repo.save(gemini, "KEY-ONE-9999")
        cipher.broken = true
        val snap = repo.snapshot()
        assertTrue(snap.keysForFfi().isEmpty())
        assertFalse(snap.keyReadable(snap.service("cloud-gemini")!!))
    }

    @Test
    fun servicesOfDifferentProvidersCoexistAndKeepTheirOrder() {
        repo.save(gemini, "k1")
        repo.save(CloudServiceSettings.suggested(CloudKind.OPENAI), "k2")
        repo.save(gemini.copy(model = "m2"), null) // updating keeps the position
        assertEquals(listOf(CloudKind.GEMINI, CloudKind.OPENAI), repo.services().map { it.kind })
    }

    @Test
    fun capabilitiesFollowTheProviderAndModels() {
        assertEquals(listOf(CloudUse.ASR, CloudUse.TRANSLATE, CloudUse.POLISH), gemini.capabilities())
        val claude = CloudServiceSettings.suggested(CloudKind.CLAUDE)
        assertFalse(claude.hasAsr)
        assertEquals(listOf(CloudUse.TRANSLATE, CloudUse.POLISH), claude.capabilities())
        val asrOnly = CloudServiceSettings(CloudKind.CUSTOM, model = "", asrModel = "w", baseUrl = "https://x.example.com/v1")
        assertEquals(listOf(CloudUse.ASR), asrOnly.capabilities())
        assertFalse(CloudServiceSettings.suggested(CloudKind.CUSTOM).hasAsr) // no speech model yet
    }

    @Test
    fun legacyUsesAreStillReadableForTheMigration() {
        settings.put("GEMINI.uses", "ASR,TRANSLATE")
        settings.put("CLAUDE.uses", "TRANSLATE,BOGUS")
        assertEquals(setOf(CloudUse.ASR, CloudUse.TRANSLATE), repo.legacyUses(CloudKind.GEMINI))
        assertEquals(setOf(CloudUse.TRANSLATE), repo.legacyUses(CloudKind.CLAUDE))
        assertTrue(repo.legacyUses(CloudKind.OPENAI).isEmpty())
    }

    @Test
    fun removingAServiceRemovesItsKeyToo() {
        repo.save(gemini, "KEY-ONE-9999")
        repo.remove(CloudKind.GEMINI)
        assertTrue(repo.services().isEmpty())
        assertFalse(repo.hasKey(CloudKind.GEMINI))
        assertTrue(keys.map.isEmpty())
    }

    @Test
    fun aCustomEndpointNeedsNoKey() {
        val custom = CloudServiceSettings.suggested(CloudKind.CUSTOM)
            .copy(model = "m", asrModel = "w", baseUrl = "https://example.com/v1")
        repo.save(custom, null)
        val snap = repo.snapshot()
        assertTrue(snap.keyReadable(snap.service("cloud-custom")!!))
    }

    @Test
    fun aThrowingKeystoreOnSaveReportsFailureAndStoresNothing() {
        cipher.throwing = true
        assertFalse(repo.save(gemini, "KEY-ONE-9999"))
        assertTrue(repo.services().isEmpty())
        assertTrue(keys.map.isEmpty())
        // Without a new key nothing is encrypted, so saving settings still works.
        assertTrue(repo.save(gemini, null))
    }

    @Test
    fun aThrowingKeystoreOnReadMeansNoKeyInsteadOfACrash() {
        repo.save(gemini, "KEY-ONE-9999")
        cipher.throwing = true
        val snap = repo.snapshot()
        assertTrue(snap.keysForFfi().isEmpty())
        assertFalse(snap.keyReadable(snap.service("cloud-gemini")!!))
        assertNull(repo.lastFour(CloudKind.GEMINI))
    }

    @Test
    fun toStringNeverContainsAKey() {
        repo.save(gemini, "AIzaSECRETKEY1234")
        assertFalse(repo.snapshot().toString().contains("SECRETKEY"))
        assertFalse(repo.services().toString().contains("SECRETKEY"))
        assertFalse(CloudKeyVault(keys, cipher).toString().contains("SECRETKEY"))
    }
}
