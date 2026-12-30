package dev.odindeck.launcher.core.network

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class ErrorUnwrapperTest {
    @Test
    fun `unwraps nested cause chain for timeout`() {
        val nested = RuntimeException("outer", IOException("mid", SocketTimeoutException("timed out")))
        val result = ErrorUnwrapper.unwrap(nested)
        assertEquals(ErrorUnwrapper.ErrorCategory.TIMEOUT, result.category)
        assertTrue(result.isRetryable)
    }

    @Test
    fun `unwraps ECONNRESET socket exception as retryable`() {
        val err = IllegalStateException("stream failed", SocketException("Connection reset by peer (ECONNRESET)"))
        val result = ErrorUnwrapper.unwrap(err)
        assertEquals(ErrorUnwrapper.ErrorCategory.CONNECTION_RESET, result.category)
        assertTrue(result.isRetryable)
    }

    @Test
    fun `unwraps TLS handshake error with self-signed hint`() {
        val err = IOException("tls fail", SSLHandshakeException("CertPathValidatorException"))
        val result = ErrorUnwrapper.unwrap(err)
        assertEquals(ErrorUnwrapper.ErrorCategory.TLS_CERTIFICATE, result.category)
        assertFalse(result.isRetryable)
        assertTrue(result.message.contains("Self-Signed"))
    }

    @Test
    fun `maps HTTP 401 403 and 429 cleanly`() {
        val body = "{}".toResponseBody("application/json".toMediaType())

        val e401 = ErrorUnwrapper.unwrap(HttpException(Response.error<String>(401, body)))
        assertEquals(ErrorUnwrapper.ErrorCategory.UNAUTHORIZED, e401.category)
        assertEquals(401, e401.httpCode)
        assertFalse(e401.isRetryable)

        val e403 = ErrorUnwrapper.unwrap(HttpException(Response.error<String>(403, body)))
        assertEquals(ErrorUnwrapper.ErrorCategory.FORBIDDEN, e403.category)
        assertTrue(e403.message.contains("kept"))

        val e429 = ErrorUnwrapper.unwrap(HttpException(Response.error<String>(429, body)))
        assertEquals(ErrorUnwrapper.ErrorCategory.RATE_LIMITED, e429.category)
        assertTrue(e429.isRetryable)
    }

    @Test
    fun `maps unknown host and connect refused as retryable`() {
        assertEquals(
            ErrorUnwrapper.ErrorCategory.UNREACHABLE_HOST,
            ErrorUnwrapper.unwrap(UnknownHostException("romm.local")).category,
        )
        assertEquals(
            ErrorUnwrapper.ErrorCategory.UNREACHABLE_HOST,
            ErrorUnwrapper.unwrap(ConnectException("Connection refused")).category,
        )
    }

    @Test
    fun `a reply that breaks off is explained without technical text`() {
        val cause = EOFException("\\n not found: limit=0 content=…")
        val endOfStream = IOException("unexpected end of stream on http://10.0.0.5:8080/...", cause)
        for (err in listOf(endOfStream, IOException("unexpected end of stream"), ProtocolException("unexpected status line"))) {
            val result = ErrorUnwrapper.unwrap(err)
            assertEquals(ErrorUnwrapper.ErrorCategory.CONNECTION_RESET, result.category)
            assertTrue(result.isRetryable)
            assertTrue(result.message.startsWith("The server closed the connection"), result.message)
        }
    }
}
