package fr.amorin.gorritoid.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

@kotlinx.serialization.Serializable
private class RelatedInfo(val changes: List<RelatedChange> = emptyList())

class GerritException(val status: Int, body: String) : Exception("Gerrit $status: ${body.trim().take(300)}")

/** Gerrit identifies a change as "<project>~<number>", the project URL-encoded. */
fun changeId(project: String, number: Int): String = encodeSegment(project) + "~" + number

fun encodeSegment(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

val json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
}

/**
 * Gerrit REST client. Authenticated calls go through the "/a/" prefix with
 * basic auth, and every JSON body starts with the ")]}'" XSSI guard.
 */
class GerritClient(
    baseUrl: String,
    private val username: String,
    private val token: String,
    private val http: OkHttpClient = defaultHttp,
) {
    val baseUrl: String = baseUrl.trim().trimEnd('/')
    val authenticated: Boolean get() = username.isNotEmpty() && token.isNotEmpty()

    fun changeUrl(project: String, number: Int) = "$baseUrl/c/$project/+/$number"

    private fun url(path: String, query: List<Pair<String, String>> = emptyList()): HttpUrl {
        val prefix = if (authenticated) "/a" else ""
        val builder = "$baseUrl$prefix$path".toHttpUrl().newBuilder()
        for ((k, v) in query) builder.addQueryParameter(k, v)
        return builder.build()
    }

    private suspend fun send(method: String, url: HttpUrl, body: RequestBody? = null): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).method(method, body).header("Accept", "application/json")
        if (authenticated) req.header("Authorization", Credentials.basic(username, token))
        http.newCall(req.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw GerritException(resp.code, text)
            text.removePrefix(")]}'").trim()
        }
    }

    private suspend inline fun <reified T> get(path: String, query: List<Pair<String, String>> = emptyList()): T =
        json.decodeFromString(send("GET", url(path, query)))

    suspend fun self(): AccountInfo = get("/accounts/self")

    suspend fun queryChanges(query: String, limit: Int, start: Int = 0): List<ChangeInfo> {
        val q = mutableListOf("q" to query, "n" to limit.toString())
        if (start > 0) q += "S" to start.toString()
        LIST_OPTIONS.forEach { q += "o" to it }
        return get("/changes/", q)
    }

    suspend fun changeDetail(id: String): ChangeInfo =
        get("/changes/$id/detail", DETAIL_OPTIONS.map { "o" to it })

    /** Published inline comments of every patch set, keyed by path, with two lines of source around them. */
    suspend fun comments(id: String): Map<String, List<CommentInfo>> =
        get("/changes/$id/comments", listOf("enable-context" to "true", "context-padding" to "2"))

    /** The relation chain of a change's current patch set, top first; empty or one entry when it stands alone. */
    suspend fun related(id: String): List<RelatedChange> =
        get<RelatedInfo>("/changes/$id/revisions/current/related").changes

    /** Unresolved threads of older patch sets, with their lines mapped onto [revision]. */
    suspend fun portedComments(id: String, revision: Int): Map<String, List<CommentInfo>> =
        get("/changes/$id/revisions/$revision/ported_comments")

    /** Diff of one file of a revision against its parent, or against patch set [base] when it is 1 or more. */
    suspend fun diff(id: String, revision: Int, path: String, base: Int = 0): DiffInfo {
        val q = mutableListOf("intraline" to "false")
        if (base > 0) q += "base" to base.toString()
        return get("/changes/$id/revisions/$revision/files/${encodeSegment(path)}/diff", q)
    }

    suspend fun setReview(id: String, revision: String, input: ReviewInput) {
        val body = json.encodeToString(ReviewInput.serializer(), input).toRequestBody(JSON_TYPE)
        send("POST", url("/changes/$id/revisions/$revision/review"), body)
    }

    /** Marks the change work in progress, or ready for review, which notifies its reviewers. */
    suspend fun setWorkInProgress(id: String, wip: Boolean) {
        send("POST", url("/changes/$id/" + if (wip) "wip" else "ready"), "{}".toRequestBody(JSON_TYPE))
    }

    suspend fun setStarred(id: String, starred: Boolean) {
        val u = url("/accounts/self/starred.changes/$id")
        if (starred) send("PUT", u, ByteArray(0).toRequestBody(null)) else send("DELETE", u)
    }

    companion object {
        val LIST_OPTIONS = listOf("LABELS", "DETAILED_ACCOUNTS", "SUBMITTABLE", "STAR")
        val DETAIL_OPTIONS = listOf("CURRENT_REVISION", "CURRENT_COMMIT", "CURRENT_FILES", "SUBMIT_REQUIREMENTS", "SUBMITTABLE", "STAR")
        private val JSON_TYPE = "application/json; charset=UTF-8".toMediaType()
        internal val defaultHttp = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
    }
}
