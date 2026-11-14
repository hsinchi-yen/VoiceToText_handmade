package app.v2c.ime.route

import android.content.Context
import androidx.core.content.edit

/**
 * [RoutePrefs] in the app-private preferences file `v2c_routes`. The keyboard (IME service) and the
 * settings page run in one process and share the same SharedPreferences instance, so a change on
 * the page applies from the next sentence. Android glue.
 */
class SharedPrefsRoutePrefs(context: Context) : RoutePrefs {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override var migrated: Boolean
        get() = prefs.getBoolean(KEY_MIGRATED, false)
        set(value) = prefs.edit { putBoolean(KEY_MIGRATED, value) }

    override var asrCloud: String?
        get() = prefs.getString(KEY_ASR_CLOUD, null)
        set(value) = putOrRemove(KEY_ASR_CLOUD, value)

    override var polishOn: Boolean
        get() = prefs.getBoolean(KEY_POLISH_ON, false)
        set(value) = prefs.edit { putBoolean(KEY_POLISH_ON, value) }

    override var polish: LlmRoute
        get() = LlmRoute.parse(prefs.getString(KEY_POLISH, null))
        set(value) = prefs.edit { putString(KEY_POLISH, value.encode()) }

    override var polishCloud: String?
        get() = prefs.getString(KEY_POLISH_CLOUD, null)
        set(value) = putOrRemove(KEY_POLISH_CLOUD, value)

    override var translate: LlmRoute
        get() = LlmRoute.parse(prefs.getString(KEY_TRANSLATE, null))
        set(value) = prefs.edit { putString(KEY_TRANSLATE, value.encode()) }

    override var translateCloud: String?
        get() = prefs.getString(KEY_TRANSLATE_CLOUD, null)
        set(value) = putOrRemove(KEY_TRANSLATE_CLOUD, value)

    private fun putOrRemove(key: String, value: String?) = prefs.edit {
        if (value == null) remove(key) else putString(key, value)
    }

    companion object {
        const val FILE = "v2c_routes"
        private const val KEY_MIGRATED = "migrated"
        private const val KEY_ASR_CLOUD = "asr_cloud"
        private const val KEY_POLISH_ON = "polish_on"
        private const val KEY_POLISH = "polish"
        private const val KEY_POLISH_CLOUD = "polish_cloud"
        private const val KEY_TRANSLATE = "translate"
        private const val KEY_TRANSLATE_CLOUD = "translate_cloud"
    }
}
