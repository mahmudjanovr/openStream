package com.openstream.app.data.remote.api

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkClientSecurityTest {

    @Test
    fun createLoggingInterceptor_returnsNullWhenNotDebug() {
        assertNull(NetworkClient.createLoggingInterceptor(isDebug = false))
    }

    @Test
    fun redactSensitiveQueryParams_redactsApiKeyTokenAndAccessToken() {
        val raw = "--> GET https://api.themoviedb.org/3/movie/popular?api_key=secret123&page=1&token=tok456&ACCESS_TOKEN=acc789 HTTP/1.1"
        val redacted = NetworkClient.redactSensitiveQueryParams(raw)

        assertFalse("Must not leak api_key", redacted.contains("secret123"))
        assertFalse("Must not leak token", redacted.contains("tok456"))
        assertFalse("Must not leak access_token", redacted.contains("acc789"))
        assertTrue("Must preserve non-sensitive query params", redacted.contains("page=1"))
        assertEquals(
            "--> GET https://api.themoviedb.org/3/movie/popular?api_key=REDACTED&page=1&token=REDACTED&ACCESS_TOKEN=REDACTED HTTP/1.1",
            redacted
        )
    }

    @Test
    fun createLoggingInterceptor_debugModeLogsRedactedUrls() {
        val loggedMessages = mutableListOf<String>()
        val loggingInterceptor = NetworkClient.createLoggingInterceptor(
            isDebug = true,
            logger = { loggedMessages.add(it) }
        )
        assertNotNull(loggingInterceptor)

        val client = OkHttpClient.Builder()
            .addInterceptor(loggingInterceptor!!)
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody("application/json".toMediaTypeOrNull()))
                    .build()
            })
            .build()

        val request = Request.Builder()
            .url("https://api.themoviedb.org/3/trending/movie/day?api_key=super_secret_key&page=2")
            .build()
        client.newCall(request).execute().close()

        assertTrue("Expected debug log output", loggedMessages.isNotEmpty())
        assertTrue("Logged output must redact api_key", loggedMessages.any { it.contains("api_key=REDACTED") })
        assertTrue("Logged output must never contain raw secret", loggedMessages.none { it.contains("super_secret_key") })
    }
}
