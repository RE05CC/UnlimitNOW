package com.opencloudgaming.opennow

import java.io.Reader
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import kotlinx.coroutines.channels.Channel

// No generated toString() on these objects. They briefly hold private OAuth material.
internal class BrowserAuthorization(val port: Int, val state: String) {
    private val redirects = Channel<AuthorizationResult>(capacity = 1)

    fun offer(raw: String): Boolean = validate(raw)?.let { redirects.trySend(it).isSuccess } == true

    fun poll(): AuthorizationResult? = redirects.tryReceive().getOrNull()

    fun validate(raw: String): AuthorizationResult? {
        if (raw.length > MAX_CALLBACK_LENGTH) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        if (uri.scheme != "http" || uri.port != port || uri.rawUserInfo != null ||
            !uri.rawFragment.isNullOrEmpty() || uri.rawPath.orEmpty().let { it != "" && it != "/" }
        ) return null
        when (uri.host?.lowercase()) {
            "localhost", "127.0.0.1", "[::1]", "::1" -> Unit
            else -> return null
        }
        val query = uri.rawQuery ?: return null
        val fields = mutableMapOf<String, String>()
        for (part in query.split('&')) {
            val name = decode(part.substringBefore('='))
            if (name != "code" && name != "state" && name != "error") continue
            if (name in fields) return null
            fields[name] = decode(part.substringAfter('=', ""))
        }
        val returned = fields["state"] ?: return null
        if (!MessageDigest.isEqual(state.toByteArray(), returned.toByteArray())) return null
        if ("error" in fields && "code" in fields) return null
        if (!fields["error"].isNullOrBlank()) return AuthorizationResult(null)
        val code = fields["code"]?.takeIf { it.isNotBlank() && it.none(Char::isISOControl) } ?: return null
        return AuthorizationResult(code)
    }

    // Bound both the request line and header block. Ignore unrelated browser requests
    // (including the preflight reachability probe) without completing the pending login.
    fun read(reader: Reader): AuthorizationResult? {
        var remaining = MAX_CALLBACK_LENGTH
        fun line(): String? {
            val value = StringBuilder()
            while (remaining-- > 0) {
                when (val char = reader.read()) {
                    -1 -> return null
                    10 -> return value.toString().removeSuffix("\r")
                    else -> value.append(char.toChar())
                }
            }
            return null
        }
        val request = line()?.split(' ', limit = 3) ?: return null
        if (request.size != 3 || request[0] != "GET" || !request[1].startsWith("/")) return null
        while (true) {
            val header = line() ?: return null
            if (header.isEmpty()) break
        }
        return validate("http://localhost:$port" + request[1])
    }

    private fun decode(value: String) = URLDecoder.decode(value, Charsets.UTF_8.name())

    private companion object { const val MAX_CALLBACK_LENGTH = 16_384 }
}

internal class AuthorizationResult(private val code: String?) {
    val denied: Boolean get() = code == null
    fun requireCode(): String = checkNotNull(code) { "NVIDIA sign-in was declined or cancelled." }
}
