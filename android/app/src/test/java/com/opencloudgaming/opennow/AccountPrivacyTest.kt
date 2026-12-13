package com.opencloudgaming.opennow

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.FormBody
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test

class AccountPrivacyTest {
    @Test fun accountCallsKeepTimingsWithoutCapturingHeadersBodiesOrRedirects() {
        val request = Request.Builder().url("https://login.nvidia.com/token?state=hidden-state")
            .header("Authorization", "Basic hidden-header")
            .header("X-Test", "hidden-custom")
            .post(FormBody.Builder().add("code_verifier", "hidden-pkce").build())
            .build()
        assertEquals("", OpenNowHttpDiagnostics.captureRequestBody(request))
        OpenNowHttpDiagnostics.record(request, "hidden-body", 400, "hidden-response", 12L,
            IllegalStateException("hidden-error"))
        val entry = OpenNowHttpDiagnostics.capture().last { it.url.endsWith("/token") }
        assertEquals(400, entry.statusCode)
        assertEquals(12L, entry.elapsedMs)
        assertEquals(0, entry.request.capturedChars)
        assertEquals(0, entry.response.capturedChars)
        assertFalse(entry.toJson().toString().contains("hidden-"))
    }

    @Test fun nonLoginDiagnosticsRedactCredentialsBeforeRetainingHeaders() {
        val request = Request.Builder().url("https://example.invalid/path?code_verifier=hidden-one&state=hidden-two")
            .header("Authorization", "GFNJWT hidden-three")
            .header("Proxy-Authorization", "Basic hidden-four")
            .header("Cookie", "name=hidden-five")
            .header("X-Api-Key", "hidden-six")
            .build()
        assertFalse(diagnosticHeaders(request.headers).contains("hidden-"))
        assertFalse(diagnosticRequestQuery(request).contains("hidden-"))
        assertFalse(redactDiagnosticUrl("https://hidden-user:hidden-pass@example.invalid/?state=hidden-state#hidden-f").contains("hidden-"))
    }

    @Test fun parserAndTextRemoveProxyUrlsStateAndAuthorizationSchemes() {
        val text = """
            Authorization: GFNJWT hidden-jwt
            Proxy-Authorization: Basic hidden-base64
            sessionProxyUrl=socks5://hidden-user:hidden-pw@example.invalid:1080
            GET /?state=hidden-id&code=hidden-code
            code_verifier=hidden-challenge&nonce=hidden-nonce
            route=https://hidden-user:hidden-pw@example.invalid/path
        """.trimIndent()
        val cleaned = sanitizeDiagnosticExport(text)
        assertFalse(cleaned.contains("hidden-"))
        assertEquals(cleaned, sanitizeDiagnosticExport(cleaned))
        val parser = buildJsonObject {
            put("sessionProxyUrl", JsonPrimitive("hidden-value"))
            put("icePwd", JsonPrimitive("hidden-word"))
            put("state", JsonPrimitive("streaming"))
        }
        val safe = sanitizeDiagnosticParserJson(parser).toString()
        assertFalse(safe.contains("hidden-"))
        assertTrue(safe.contains("streaming"))
    }

    @Test fun backupsNeverExportOrChangeTheLocalProxy() {
        val source = AppSettings(stream = StreamSettings(
            sessionProxyEnabled = true, sessionProxyUrl = "https://hidden:private@example.invalid:123",
        ))
        val bytes = encodeSettingsBackup(source)
        assertFalse(bytes.toString(Charsets.UTF_8).contains("private"))
        val remote = decodeSettingsBackup(bytes.inputStream())
        assertFalse(remote.stream.sessionProxyEnabled)
        assertTrue(remote.stream.sessionProxyUrl.isEmpty())
        val legacy = bytes.toString(Charsets.UTF_8)
            .replace("\"sessionProxyEnabled\":false", "\"sessionProxyEnabled\":true")
            .replace("\"sessionProxyUrl\":\"\"", "\"sessionProxyUrl\":\"http://other.invalid:123\"")
        val retained = decodeSettingsBackup(legacy.byteInputStream(), source)
        assertTrue(retained.stream.sessionProxyUrl == source.stream.sessionProxyUrl)
        assertTrue(retained.stream.sessionProxyEnabled)
    }
}
