package dev.odindeck.launcher.core.network

import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

/**
 * Unwraps nested exceptions (cause chains) into concise, actionable user-facing messages
 * while preserving diagnostic hints for LAN self-hosted services (RomM, Apollo, Playnite Bridge).
 */
object ErrorUnwrapper {
    enum class ErrorCategory {
        UNAUTHORIZED,
        FORBIDDEN,
        RATE_LIMITED,
        CONFLICT,
        NOT_FOUND,
        SERVER_ERROR,
        TIMEOUT,
        TLS_CERTIFICATE,
        CONNECTION_RESET,
        UNREACHABLE_HOST,
        SERIALIZATION,
        STORAGE,
        UNKNOWN,
    }

    data class FriendlyError(
        val category: ErrorCategory,
        val message: String,
        val httpCode: Int? = null,
        val isRetryable: Boolean = false,
    )

    fun unwrap(throwable: Throwable): FriendlyError {
        val root = rootCause(throwable)
        return when (root) {
            is HttpException -> mapHttpCode(root.code())
            is SocketTimeoutException ->
                FriendlyError(
                    category = ErrorCategory.TIMEOUT,
                    message = "Connection timed out. Check if the server is awake and reachable on your LAN.",
                    isRetryable = true,
                )
            is SSLHandshakeException, is SSLException ->
                FriendlyError(
                    category = ErrorCategory.TLS_CERTIFICATE,
                    message = "TLS certificate error. Enable 'Trust Self-Signed LAN Certs' in Settings if using a local HTTPS server.",
                    isRetryable = false,
                )
            is UnknownHostException ->
                FriendlyError(
                    category = ErrorCategory.UNREACHABLE_HOST,
                    message = "Server host not found. Verify the IP address, hostname, and Wi-Fi connection.",
                    isRetryable = true,
                )
            is ConnectException ->
                FriendlyError(
                    category = ErrorCategory.UNREACHABLE_HOST,
                    message = "Connection refused. Confirm the server is running and the port is open in your firewall.",
                    isRetryable = true,
                )
            is SocketException -> mapSocketException(root)
            is EOFException, is ProtocolException -> incompleteReply()
            is SerializationException ->
                FriendlyError(
                    category = ErrorCategory.SERIALIZATION,
                    message = "Unexpected response format from server. Check server version compatibility.",
                    isRetryable = false,
                )
            is IOException -> mapIoException(root)
            else ->
                FriendlyError(
                    category = ErrorCategory.UNKNOWN,
                    message = root.message?.takeIf { it.isNotBlank() } ?: "An unexpected error occurred.",
                    isRetryable = false,
                )
        }
    }

    fun mapHttpCode(code: Int): FriendlyError =
        when (code) {
            400 ->
                FriendlyError(
                    category = ErrorCategory.UNKNOWN,
                    message = "Bad request (HTTP 400). Check request payload or server compatibility.",
                    httpCode = code,
                    isRetryable = false,
                )
            401 ->
                FriendlyError(
                    category = ErrorCategory.UNAUTHORIZED,
                    message = "Authentication failed (401). Please verify or re-pair your API token.",
                    httpCode = code,
                    isRetryable = false,
                )
            403 ->
                FriendlyError(
                    category = ErrorCategory.FORBIDDEN,
                    message = "Access denied (403). Your token may be missing a required scope; credentials were kept.",
                    httpCode = code,
                    isRetryable = false,
                )
            404 ->
                FriendlyError(
                    category = ErrorCategory.NOT_FOUND,
                    message = "Requested resource was not found on the server (404).",
                    httpCode = code,
                    isRetryable = false,
                )
            408 ->
                FriendlyError(
                    category = ErrorCategory.TIMEOUT,
                    message = "The server took too long to answer (408). Try again shortly.",
                    httpCode = code,
                    isRetryable = true,
                )
            409 ->
                FriendlyError(
                    category = ErrorCategory.CONFLICT,
                    message = "Sync conflict detected (409). Choose which save version to keep.",
                    httpCode = code,
                    isRetryable = false,
                )
            429 ->
                FriendlyError(
                    category = ErrorCategory.RATE_LIMITED,
                    message = "Rate limit reached (429). Pausing briefly before retrying.",
                    httpCode = code,
                    isRetryable = true,
                )
            in 500..599 ->
                FriendlyError(
                    category = ErrorCategory.SERVER_ERROR,
                    message = "Server returned an internal error ($code). Try again shortly.",
                    httpCode = code,
                    isRetryable = true,
                )
            else ->
                FriendlyError(
                    category = ErrorCategory.UNKNOWN,
                    message = "Server returned HTTP $code.",
                    httpCode = code,
                    isRetryable = code >= 500,
                )
        }

    private fun incompleteReply() =
        FriendlyError(
            category = ErrorCategory.CONNECTION_RESET,
            message = "The server closed the connection before it finished answering. Try again.",
            isRetryable = true,
        )

    private fun mapSocketException(err: SocketException): FriendlyError {
        val msg = err.message.orEmpty().lowercase()
        return if (msg.contains("reset") || msg.contains("econnreset") || msg.contains("broken pipe")) {
            FriendlyError(
                category = ErrorCategory.CONNECTION_RESET,
                message = "Connection was reset by the server. Resumable transfers will continue automatically.",
                isRetryable = true,
            )
        } else {
            FriendlyError(
                category = ErrorCategory.UNREACHABLE_HOST,
                message = "Network socket interrupted (${err.message ?: "disconnected"}).",
                isRetryable = true,
            )
        }
    }

    private fun mapIoException(err: IOException): FriendlyError {
        val msg = err.message.orEmpty().lowercase()
        return when {
            msg.contains("unexpected end of stream") -> incompleteReply()
            msg.contains("enospc") || msg.contains("no space left") ->
                FriendlyError(
                    category = ErrorCategory.STORAGE,
                    message = "Not enough free storage space to complete this operation.",
                    isRetryable = false,
                )
            msg.contains("econnreset") || msg.contains("connection reset") ->
                FriendlyError(
                    category = ErrorCategory.CONNECTION_RESET,
                    message = "Connection was reset by peer. Safe to retry.",
                    isRetryable = true,
                )
            else ->
                FriendlyError(
                    category = ErrorCategory.UNKNOWN,
                    message = err.message?.takeIf { it.isNotBlank() } ?: "I/O error occurred.",
                    isRetryable = true,
                )
        }
    }

    private fun rootCause(throwable: Throwable): Throwable {
        var current = throwable
        val visited = mutableSetOf<Throwable>()
        while (current !is HttpException && current.cause != null && visited.add(current)) {
            current = current.cause!!
        }
        return current
    }
}
