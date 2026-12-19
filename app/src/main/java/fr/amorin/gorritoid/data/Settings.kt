package fr.amorin.gorritoid.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

@Serializable
data class Filter(val name: String, val query: String)

data class Settings(
    val url: String = "",
    val username: String = "",
    val token: String = "",
    val bugUrl: String = DEFAULT_BUG_URL,
    val bots: List<String> = DEFAULT_BOTS,
    /** Accounts whose votes are hidden, e.g. a low-value third-party CI. */
    val hiddenVoters: List<String> = emptyList(),
    /** Zuul to ask for live job status; empty turns it off. */
    val zuulUrl: String = DEFAULT_ZUUL_URL,
    val filters: List<Filter> = DEFAULT_FILTERS,
) {
    val configured get() = url.isNotBlank()

    companion object {
        const val DEFAULT_URL = "https://review.opendev.org"
        const val DEFAULT_BUG_URL = "https://bugs.launchpad.net/bugs/{id}"
        const val DEFAULT_ZUUL_URL = "https://zuul.opendev.org"
        val DEFAULT_BOTS = listOf("Zuul")
        val DEFAULT_FILTERS = listOf(
            Filter("My changes", "owner:self"),
            Filter("Reviewing", "reviewer:self -owner:self"),
            Filter("Starred", "is:starred"),
        )
        val ANONYMOUS_FILTERS = listOf(Filter("Recent", "status:open"))
    }
}

/** Settings live in app-private SharedPreferences; backups are disabled in the manifest. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("gorritoid", Context.MODE_PRIVATE)
    private val filtersSerializer = ListSerializer(Filter.serializer())

    fun load(): Settings = Settings(
        url = prefs.getString("url", "") ?: "",
        username = prefs.getString("username", "") ?: "",
        token = prefs.getString("token", "") ?: "",
        bugUrl = prefs.getString("bug_url", null) ?: Settings.DEFAULT_BUG_URL,
        bots = prefs.getString("bots", null)?.let(::splitList) ?: Settings.DEFAULT_BOTS,
        hiddenVoters = prefs.getString("hidden_voters", null)?.let(::splitList) ?: emptyList(),
        zuulUrl = prefs.getString("zuul_url", null) ?: Settings.DEFAULT_ZUUL_URL,
        filters = prefs.getString("filters", null)
            ?.let { runCatching { json.decodeFromString(filtersSerializer, it) }.getOrNull() }
            ?: Settings.DEFAULT_FILTERS,
    )

    fun save(s: Settings) {
        prefs.edit()
            .putString("url", s.url.trim().trimEnd('/'))
            .putString("username", s.username.trim())
            .putString("token", s.token.trim())
            .putString("bug_url", s.bugUrl.trim())
            .putString("bots", s.bots.joinToString(", "))
            .putString("hidden_voters", s.hiddenVoters.joinToString(", "))
            .putString("zuul_url", s.zuulUrl.trim().trimEnd('/'))
            .putString("filters", json.encodeToString(filtersSerializer, s.filters))
            .apply()
    }
}

fun splitList(s: String): List<String> = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }
