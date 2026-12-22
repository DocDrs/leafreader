package app.leafreader

import app.leafreader.data.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BookHubHttpTest {
    @get:org.junit.Rule val temporaryFolder = org.junit.rules.TemporaryFolder()
    @Test fun loopbackHttpLoginPaginationDirectoryAndTextRoundTrip() = runBlocking {
        val server = MockWebServer(); server.start()
        try {
            listOf(BookHubFixtures.session(), BookHubFixtures.page(next = "cursor-2"), BookHubFixtures.page("public:2"), BookHubFixtures.txtManifest())
                .forEach { server.enqueue(MockResponse().setBody(BookHubFixtures.envelope(it))) }
            server.enqueue(MockResponse().setBody(BookHubFixtures.firstText))
            val client = BookHubClient(ServiceOrigin("http://127.0.0.1:${server.port}"))
            client.login("fixture-user", "fixture-password")
            val source = BookHubSource(client)
            val page = source.browse("灯", null); source.browse("灯", page.nextCursor)
            val directory = source.chapters("public:1")
            assertTrue(source.chapter("public:1", directory[0].id).text.contains("灯亮了"))
            val requests = (0 until 5).map { server.takeRequest(2, TimeUnit.SECONDS)!! }
            assertEquals("POST", requests[0].method); assertEquals("/api/v1/auth/login", requests[0].path)
            assertTrue(requests[0].body.readUtf8().contains("fixture-password"))
            assertTrue(requests[2].path!!.contains("cursor=cursor-2"))
            assertEquals("Bearer fixture-access", requests[1].getHeader("Authorization"))
            assertNull(requests[4].getHeader("Authorization"))
        } finally { server.shutdown() }
    }
    @Test fun redirectAuthenticationPreparingAndMalformedResponsesAreExplicit() = runBlocking {
        val server = MockWebServer(); server.start()
        try {
            val client = BookHubClient(ServiceOrigin("http://127.0.0.1:${server.port}"))
            for ((response, kind) in listOf(
                MockResponse().setResponseCode(302).setHeader("Location", "https://invalid.example/no-follow") to FailureKind.NETWORK,
                MockResponse().setResponseCode(401).setBody("{\"code\":\"SESSION_REVOKED\"}") to FailureKind.AUTH,
                MockResponse().setResponseCode(403) to FailureKind.FORBIDDEN,
                MockResponse().setResponseCode(202).setBody("{}") to FailureKind.PREPARING,
                MockResponse().setBody("not-json") to FailureKind.PROTOCOL
            )) {
                server.enqueue(MockResponse().setBody(BookHubFixtures.envelope(BookHubFixtures.session())))
                client.login("fixture", "fixture-password") // each revoked-session case starts independently
                server.enqueue(response)
                try { client.api("/me/bookshelf"); fail("Expected $kind") } catch (e: SourceProblem) { assertEquals(kind, e.kind) }
            }
            assertEquals(10, server.requestCount)
        } finally { server.shutdown() }
    }
    @Test fun longEpubAccessAboveOldLimitReadsChapterAndKeepsOtherLimits() = runBlocking {
        val server = MockWebServer(); server.start()
        try {
            val manifest = BookHubFixtures.epubManifest()
            val spine = org.json.JSONArray()
            val resources = org.json.JSONArray()
            val toc = org.json.JSONArray()
            for (n in 0 until 2400) {
                val id = "section-$n"
                spine.put(id)
                resources.put(BookHubFixtures.resource(id).put("mediaType", "application/xhtml+xml")
                    .put("url", "/api/v1/books/public%3A1/resources/$id?ticket=" + "x".repeat(900)))
                toc.put(org.json.JSONObject().put("label", "章节 $n").put("resourceId", id)
                    .put("href", "/api/v1/books/public%3A1/resources/$id"))
            }
            manifest.put("spine", spine).put("resources", resources).put("toc", toc)
            val payload = BookHubFixtures.envelope(manifest)
            assertTrue(payload.toByteArray().size > 2 * 1024 * 1024)
            assertTrue(payload.toByteArray().size < BOOKHUB_ACCESS_MAX_BYTES)
            server.enqueue(MockResponse().setBody(BookHubFixtures.envelope(BookHubFixtures.session())))
            server.enqueue(MockResponse().setBody(payload))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/xhtml+xml").setBody("<html><body><p>合成长篇正文</p></body></html>"))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/xhtml+xml").setBody("<html><body><p>下一章</p></body></html>"))
            val client = BookHubClient(ServiceOrigin("http://127.0.0.1:${server.port}"))
            client.login("fixture-user", "fixture-password")
            val cacheRoot = temporaryFolder.newFolder("bookhub-large-access")
            val cache = app.leafreader.offline.OfflineStore(cacheRoot, BookHubSource.ownerId(client))
            val source = BookHubSource(client, cache)
            val directory = source.chapters("public:1")
            assertEquals(2400, directory.size)
            assertEquals("章节 1200", directory[1200].title)
            val chapter = source.chapter("public:1", directory[1200].id)
            assertTrue(chapter.text.contains("合成长篇正文"))
            val requestsBeforeOffline = server.requestCount
            val offline = object : app.leafreader.offline.ConnectionState {
                override val online = false
                override val wifi = false
            }
            val reopened = BookHubSource(client, cache, offline)
            val offlineDirectory = reopened.chapters("public:1")
            assertEquals(directory, offlineDirectory)
            assertEquals(chapter.text, reopened.chapter("public:1", directory[1200].id).text)
            assertEquals(requestsBeforeOffline, server.requestCount)
            server.enqueue(MockResponse().setChunkedBody("x".repeat(2 * 1024 * 1024 + 1), 8192))
            try { client.api("/me/bookshelf"); fail("ordinary API must remain bounded") }
            catch (e: SourceProblem) { assertEquals("BH_RESPONSE_SIZE", e.diagnostic) }
            server.enqueue(MockResponse().setBody("x".repeat(BOOKHUB_ACCESS_MAX_BYTES + 1)))
            try { client.api("/books/public%3A1/access"); fail("access must remain bounded") }
            catch (e: SourceProblem) { assertEquals("BH_ACCESS_SIZE", e.diagnostic) }
            server.enqueue(MockResponse().setBody("x".repeat(4 * 1024 * 1024 + 1)))
            try { client.resource("/api/v1/books/public%3A1/resources/large"); fail("body must remain bounded") }
            catch (e: SourceProblem) { assertEquals("BH_RESOURCE_SIZE", e.diagnostic) }
        } finally { server.shutdown() }
    }
    @Test fun disconnectedLoopbackServerProducesNetworkFailure() = runBlocking {
        val server = MockWebServer(); server.start(); val port = server.port; server.shutdown()
        val client = BookHubClient(ServiceOrigin("http://127.0.0.1:$port"))
        try { client.login("fixture", "fixture-password"); fail("Expected network failure") }
        catch (e: SourceProblem) { assertEquals(FailureKind.NETWORK, e.kind) }
    }
}
