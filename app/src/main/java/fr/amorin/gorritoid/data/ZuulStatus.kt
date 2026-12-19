package fr.amorin.gorritoid.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** One queue item of Zuul's status API: a change being tested in a pipeline. */
@Serializable
data class ZuulItem(
    val id: String = "",
    val live: Boolean = true,
    @SerialName("item_ahead") val itemAhead: String? = null,
    val jobs: List<ZuulJobStatus> = emptyList(),
)

@Serializable
data class ZuulJobStatus(
    val name: String = "",
    val pipeline: String? = null,
    val result: String? = null,
    /** Relative stream URL, set once the job started. */
    val url: String? = null,
    @SerialName("report_url") val reportUrl: String? = null,
    @SerialName("elapsed_time") val elapsedMs: Long? = null,
    @SerialName("remaining_time") val remainingMs: Long? = null,
    val voting: Boolean = true,
)

enum class LiveState { QUEUED, RUNNING, DONE }

/** A job as shown live: [result] is set once it is [LiveState.DONE]; [progress] in percent while running. */
data class LiveJob(
    val name: String,
    val state: LiveState,
    val result: String?,
    val progress: Int?,
    val voting: Boolean,
    val url: String?,
) {
    val passed get() = result == "SUCCESS" || result == "SKIPPED"
}

/** A change's run in one pipeline, with how many items are ahead of it in a dependent queue. */
data class LiveRun(val pipeline: String, val jobs: List<LiveJob>, val ahead: Boolean) {
    val done get() = jobs.count { it.state == LiveState.DONE }
    val failing get() = jobs.any { it.state == LiveState.DONE && !it.passed && it.voting }
}

/**
 * The jobs of a change in Zuul, as the gerrit_3_zuul_status script shows
 * them: queued until a stream URL appears, then running with a progress
 * from elapsed and remaining time, then done with a result. Items that are
 * not live (dependencies tested along) are left out.
 */
fun liveRuns(items: List<ZuulItem>, zuulUrl: String, tenant: String): List<LiveRun> {
    val base = zuulUrl.trimEnd('/')
    return items.filter { it.live && it.jobs.isNotEmpty() }.map { item ->
        val jobs = item.jobs.map { j ->
            val state = when {
                j.result != null -> LiveState.DONE
                j.url != null -> LiveState.RUNNING
                else -> LiveState.QUEUED
            }
            val progress = if (state == LiveState.RUNNING && j.elapsedMs != null && j.remainingMs != null && j.elapsedMs + j.remainingMs > 0) {
                (100 * j.elapsedMs / (j.elapsedMs + j.remainingMs)).toInt()
            } else null
            val url = when (state) {
                LiveState.DONE -> j.reportUrl
                LiveState.RUNNING -> j.url?.let { if (it.startsWith("http")) it else "$base/t/$tenant/$it" }
                LiveState.QUEUED -> null
            }
            LiveJob(j.name, state, j.result, progress, j.voting, url)
        }
        LiveRun(item.jobs.firstNotNullOfOrNull { it.pipeline } ?: "", jobs, item.itemAhead != null)
    }
}

private val zuulLink = Regex("""(https?://[^\s/]+(?:/[^\s/]+)*?)/t/([\w.-]+)/build(?:set)?/""")

/**
 * The Zuul tenant of a change: from Zuul's own links in its messages when
 * there are some, else the project's first path segment (openstack/nova →
 * openstack), as opendev names its tenants.
 */
fun zuulTenant(messages: List<ChangeMessageInfo>, project: String): String =
    messages.asReversed().firstNotNullOfOrNull { zuulLink.find(it.message)?.groupValues?.get(2) }
        ?: project.substringBefore('/')

class ZuulException(val status: Int) : java.io.IOException("Zuul $status")

/** Reads Zuul's public status API; no authentication. */
class ZuulClient(zuulUrl: String, private val http: OkHttpClient = GerritClient.defaultHttp) {
    private val base = zuulUrl.trim().trimEnd('/')

    suspend fun status(tenant: String, change: Int, patchSet: Int): List<ZuulItem> = withContext(Dispatchers.IO) {
        val url = "$base/api/tenant/".toHttpUrl().newBuilder()
            .addPathSegment(tenant).addPathSegments("status/change").addPathSegment("$change,$patchSet").build()
        http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { resp ->
            if (!resp.isSuccessful) throw ZuulException(resp.code)
            json.decodeFromString(resp.body?.string().orEmpty().ifBlank { "[]" })
        }
    }
}
