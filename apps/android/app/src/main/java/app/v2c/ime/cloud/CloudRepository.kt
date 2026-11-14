package app.v2c.ime.cloud

import android.content.Context
import app.v2c.ime.ffi.CloudServiceConfig
import app.v2c.ime.ffi.CloudUse

/**
 * What the keyboard and the FFI need from the stored settings: the services plus the readable
 * keys. [toString] never prints a key.
 */
class CloudSnapshot(
    val services: List<CloudServiceSettings>,
    private val keys: Map<String, String>,
) {
    /** Services that can be handed to the FFI (at least one capability). */
    fun configs(): List<CloudServiceConfig> =
        services.filter { it.capabilities().isNotEmpty() }.map { it.toConfig() }

    /** id to key, for [app.v2c.ime.ffi.V2cFfi.setCloudServices]. Do not log. */
    fun keysForFfi(): Map<String, String> = keys

    fun service(id: String): CloudServiceSettings? = services.firstOrNull { it.id == id }

    /** True when the service has a readable key, or its provider does not need one. */
    fun keyReadable(service: CloudServiceSettings): Boolean =
        !service.kind.keyRequired || keys.containsKey(service.id)

    override fun toString(): String = "CloudSnapshot(services=${services.size})"

    companion object {
        val EMPTY = CloudSnapshot(emptyList(), emptyMap())
    }
}

/**
 * Cloud service settings in the app-private preferences plus the encrypted keys in [vault].
 * Settings never contain keys. One service per provider; which purpose uses which service is
 * stored in the routes ([app.v2c.ime.route.RoutePrefs]). The per-service `uses` of older versions
 * is only read once, by the route migration ([legacyUses]).
 */
class CloudRepository(
    private val store: KeyValueStore,
    private val vault: CloudKeyVault,
) {
    fun services(): List<CloudServiceSettings> =
        (store.get(KEY_KINDS) ?: "")
            .split(',')
            .mapNotNull { CloudKind.parse(it) }
            .distinct()
            .map { read(it) }

    fun service(kind: CloudKind): CloudServiceSettings? = services().firstOrNull { it.kind == kind }

    /**
     * Stores [settings] and, when [apiKey] is not blank, its key (blank keeps the existing key).
     * Returns false when the key could not be encrypted (settings are then left unchanged).
     */
    fun save(settings: CloudServiceSettings, apiKey: String?): Boolean {
        if (!apiKey.isNullOrBlank() && !vault.put(settings.id, apiKey)) return false
        // An update keeps the service's place; a new one goes last.
        val kinds = services().map { it.kind }.let { if (settings.kind in it) it else it + settings.kind }
        write(settings)
        store.put(KEY_KINDS, kinds.joinToString(",") { it.name })
        return true
    }

    /** What an older version stored as the service's uses (read once by the route migration). */
    fun legacyUses(kind: CloudKind): Set<CloudUse> =
        (store.get("${kind.name}.$F_USES") ?: "")
            .split(',')
            .mapNotNull { n -> CloudUse.entries.firstOrNull { it.name == n } }
            .toSet()

    /** Removes the service and its key. */
    fun remove(kind: CloudKind) {
        val rest = services().filter { it.kind != kind }
        store.put(KEY_KINDS, rest.joinToString(",") { it.kind.name })
        listOf(F_MODEL, F_ASR_MODEL, F_BASE_URL, F_USES).forEach { store.remove("${kind.name}.$it") }
        vault.remove(kind.serviceId)
    }

    /** Deletes only the stored key (the endpoint changed, so it must not go to the new host). */
    fun removeKey(kind: CloudKind) = vault.remove(kind.serviceId)

    fun hasKey(kind: CloudKind): Boolean = vault.has(kind.serviceId)

    fun lastFour(kind: CloudKind): String? = vault.lastFour(kind.serviceId)

    /** Settings plus every key that can be decrypted. */
    fun snapshot(): CloudSnapshot {
        val list = services()
        val keys = HashMap<String, String>()
        for (s in list) vault.get(s.id)?.let { keys[s.id] = it }
        return CloudSnapshot(list, keys)
    }

    private fun read(kind: CloudKind): CloudServiceSettings = CloudServiceSettings(
        kind = kind,
        model = store.get("${kind.name}.$F_MODEL") ?: kind.suggestedModel,
        asrModel = store.get("${kind.name}.$F_ASR_MODEL") ?: kind.suggestedAsrModel,
        baseUrl = store.get("${kind.name}.$F_BASE_URL") ?: "",
    )

    private fun write(s: CloudServiceSettings) {
        store.put("${s.kind.name}.$F_MODEL", s.model)
        store.put("${s.kind.name}.$F_ASR_MODEL", s.asrModel)
        store.put("${s.kind.name}.$F_BASE_URL", s.baseUrl)
    }

    companion object {
        /** Production wiring: app-private preferences plus the Keystore cipher. Android glue. */
        fun create(context: Context): CloudRepository {
            val app = context.applicationContext
            return CloudRepository(
                SharedPrefsKeyValueStore(app, SETTINGS_FILE),
                CloudKeyVault(SharedPrefsKeyValueStore(app, KEYS_FILE), KeystoreSecretCipher()),
            )
        }

        const val SETTINGS_FILE = "v2c_cloud"
        const val KEYS_FILE = "v2c_cloud_keys"
        private const val KEY_KINDS = "kinds"
        private const val F_MODEL = "model"
        private const val F_ASR_MODEL = "asr_model"
        private const val F_BASE_URL = "base_url"
        private const val F_USES = "uses"
    }
}
