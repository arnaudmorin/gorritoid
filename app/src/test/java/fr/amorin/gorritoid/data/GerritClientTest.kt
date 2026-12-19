package fr.amorin.gorritoid.data

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Credentials
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Writes are checked against a fake server, never a real change. */
class GerritClientTest {
    private val server = MockWebServer()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.shutdown()

    private fun client(user: String = "alice", token: String = "tok") = GerritClient(server.url("/").toString(), user, token)

    @Test
    fun queryStripsXssiAndUsesAuthPrefix() = runTest {
        server.enqueue(MockResponse().setBody(")]}'\n[{\"id\":\"x\",\"_number\":42,\"project\":\"a/b\",\"_more_changes\":true}]"))
        val changes = client().queryChanges("(owner:self) status:open", 25, 50)
        assertEquals(42, changes.single().number)
        assertTrue(changes.single().moreChanges)
        val req = server.takeRequest()
        assertEquals("/a/changes/", req.requestUrl!!.encodedPath)
        assertEquals("(owner:self) status:open", req.requestUrl!!.queryParameter("q"))
        assertEquals("50", req.requestUrl!!.queryParameter("S"))
        assertEquals(GerritClient.LIST_OPTIONS, req.requestUrl!!.queryParameterValues("o"))
        assertEquals(Credentials.basic("alice", "tok"), req.getHeader("Authorization"))
    }

    @Test
    fun anonymousCallsHaveNoPrefixNorAuth() = runTest {
        server.enqueue(MockResponse().setBody(")]}'\n[]"))
        client("", "").queryChanges("status:open", 1)
        val req = server.takeRequest()
        assertEquals("/changes/", req.requestUrl!!.encodedPath)
        assertNull(req.getHeader("Authorization"))
    }

    @Test
    fun setReviewReply() = runTest {
        server.enqueue(MockResponse().setBody(")]}'\n{\"labels\":{}}"))
        val t = Thread("a/b.py", listOf(CommentInfo(id = "abc", line = 12, patchSet = 3)))
        client().setReview(changeId("foo/bar", 42), "3", ReviewInput(comments = mapOf(t.path to listOf(t.reply("Done", false)))))
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/a/changes/foo%2Fbar~42/revisions/3/review", req.requestUrl!!.encodedPath)
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        val comment = body["comments"]!!.jsonObject["a/b.py"]!!.jsonArray.single() as JsonObject
        assertEquals("abc", comment["in_reply_to"]!!.jsonPrimitive.content)
        assertEquals("Done", comment["message"]!!.jsonPrimitive.content)
        assertEquals("false", comment["unresolved"]!!.jsonPrimitive.content)
        assertEquals("12", comment["line"]!!.jsonPrimitive.content)
        assertFalse("range" in comment)
        assertFalse("side" in comment)
        assertFalse("message" in body)
    }

    @Test
    fun vote() = runTest {
        server.enqueue(MockResponse().setBody(")]}'\n{}"))
        client().setReview(changeId("p", 1), "current", ReviewInput(message = "lgtm", labels = mapOf("Code-Review" to 1)))
        val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("1", body["labels"]!!.jsonObject["Code-Review"]!!.jsonPrimitive.content)
        assertEquals("lgtm", body["message"]!!.jsonPrimitive.content)
        assertFalse("comments" in body)
    }

    @Test
    fun star() = runTest {
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(204))
        val id = changeId("openstack/nova", 42)
        client().setStarred(id, true)
        client().setStarred(id, false)
        val put = server.takeRequest()
        val del = server.takeRequest()
        assertEquals("PUT /a/accounts/self/starred.changes/openstack%2Fnova~42", "${put.method} ${put.requestUrl!!.encodedPath}")
        assertEquals("DELETE /a/accounts/self/starred.changes/openstack%2Fnova~42", "${del.method} ${del.requestUrl!!.encodedPath}")
    }

    @Test
    fun wipAndReadyPostToTheirEndpoints() = runTest {
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(MockResponse().setResponseCode(200))
        val id = changeId("openstack/nova", 42)
        client().setWorkInProgress(id, false)
        client().setWorkInProgress(id, true)
        val ready = server.takeRequest()
        val wip = server.takeRequest()
        assertEquals("POST /a/changes/openstack%2Fnova~42/ready", "${ready.method} ${ready.requestUrl!!.encodedPath}")
        assertEquals("{}", ready.body.readUtf8())
        assertEquals("POST /a/changes/openstack%2Fnova~42/wip", "${wip.method} ${wip.requestUrl!!.encodedPath}")
    }

    @Test
    fun diffEncodesThePathAsOneSegment() = runTest {
        server.enqueue(MockResponse().setBody(")]}'\n{\"content\":[{\"ab\":[\"x\"]}]}"))
        val d = client().diff(changeId("p", 1), 2, "dir/my file.py", base = 1)
        assertEquals(listOf("x"), d.content.single().ab)
        val url = server.takeRequest().requestUrl!!
        assertEquals("/a/changes/p~1/revisions/2/files/dir%2Fmy%20file.py/diff", url.encodedPath)
        assertEquals("1", url.queryParameter("base"))
    }

    @Test
    fun errorsCarryStatus() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("not allowed"))
        val e = runCatching { client().self() }.exceptionOrNull() as GerritException
        assertEquals(403, e.status)
    }
}
