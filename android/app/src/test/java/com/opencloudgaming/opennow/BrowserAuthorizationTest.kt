package com.opencloudgaming.opennow

import java.io.StringReader
import org.junit.Assert.*
import org.junit.Test

class BrowserAuthorizationTest {
    private val attempt = BrowserAuthorization(2259, "test-state")
    private val query = "state=test-state&code=fixture%2Bcode"
    private val local = "http://localhost:2259"

    @Test fun redirectsMustMatchTheActiveAttemptBeforeTheyEnterTheQueue() {
        for (target in listOf(
            "https://localhost:2259/?$query", "http://localhost:6460/?$query",
            "http://example.invalid:2259/?$query", "$local/not-root?$query",
            "http://name@localhost:2259/?$query", "$local/?code=test",
            "$local/?code=fixture&state=old", "$local/?$query&state=test-state",
            "$local/?$query&code=second", "$local/?$query&error=both",
            "$local/?$query#fragment", "$local/?state=test-state&code=bad%00code",
        )) assertFalse(attempt.offer(target))
        assertNull(attempt.poll())
        assertTrue(attempt.offer("$local/?$query"))
        assertEquals("fixture+code", attempt.poll()?.requireCode())
        assertNull(attempt.poll())
    }

    @Test fun bothLoopbackFamiliesAndTheRegisteredRootAreSupported() {
        for (host in listOf("127.0.0.1", "[::1]", "localhost")) {
            val result = attempt.validate("http://$host:2259?$query")
            assertEquals("fixture+code", result?.requireCode())
            assertFalse(result.toString().contains("fixture"))
        }
    }

    @Test fun cancellationMustMatchStateAndNeverEchoesExternalErrorText() {
        assertNull(attempt.validate("$local/?error=ignore"))
        val result = checkNotNull(attempt.validate("$local/?state=test-state&error=private-example"))
        assertTrue(result.denied)
        val error = assertThrows(IllegalStateException::class.java) { result.requireCode() }
        assertFalse(error.message.orEmpty().contains("private-example"))
    }

    @Test fun listenerBoundsInputAndIgnoresProbesAndIncompleteRequests() {
        fun request(target: String, headers: String = "Host: localhost:2259") =
            attempt.read(StringReader("GET $target HTTP/1.1\r\n$headers\r\n\r\n"))
        assertNull(request("/opennow-callback-probe"))
        assertNull(request("/?$query", "large".repeat(5_000)))
        assertNull(attempt.read(StringReader("GET /?$query HTTP/1.1\r\n")))
        assertNull(request("/?state=test-state&code=%zz"))
        assertEquals("fixture+code", request("/?$query")?.requireCode())
    }
}
