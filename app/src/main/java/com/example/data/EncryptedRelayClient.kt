package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.UUID

data class RelayUploadResult(
    val blobId: String,
    val relayCode: String
)

/**
 * 3-tier CORS-enabled ephemeral encrypted relay client (100% R8-safe using org.json.JSONObject).
 * Uploads ONLY opaque AES-256-GCM ciphertext (salt + iv + ciphertext, zero image headers):
 *   1. Primary  (r=bb): POST https://bytebin.lucko.me/post (application/octet-stream)
 *   2. Secondary(r=pd): POST https://api.pastes.dev/post (text/plain Base64-URL)
 *   3. Tertiary (r=tf): Multipart POST https://tmpfiles.org/api/v1/upload (file field "file")
 */
object EncryptedRelayClient {
    private const val BYTEBIN_POST_URL = "https://bytebin.lucko.me/post"
    private const val BYTEBIN_GET_PREFIX = "https://bytebin.lucko.me/"
    private const val PASTESDEV_POST_URL = "https://api.pastes.dev/post"
    private const val PASTESDEV_GET_PREFIX = "https://api.pastes.dev/"
    private const val TMPFILES_POST_URL = "https://tmpfiles.org/api/v1/upload"
    private const val TMPFILES_DL_PREFIX = "https://tmpfiles.org/dl/"
    private const val PASTERS_URL = "https://paste.rs/" // legacy download compat only

    private const val USER_AGENT = "GhostDrop/2.1 (Android)"
    private const val TIMEOUT_MS = 25_000
    private const val MAX_DOWNLOAD_BYTES = 20 * 1024 * 1024

    private val SINGLE_SEGMENT_ID_REGEX = Regex("^[A-Za-z0-9_-]{3,64}$")
    private val TMPFILES_PATH_REGEX = Regex("^[A-Za-z0-9_-]{3,32}/[A-Za-z0-9._-]{1,64}$")

    suspend fun uploadEncryptedBlob(ciphertext: ByteArray): Result<RelayUploadResult> =
        withContext(Dispatchers.IO) {
            val errors = mutableListOf<String>()

            // 1. Primary (r=bb): bytebin.lucko.me/post (raw octet-stream)
            val bytebinAttempt = runCatching { uploadToBytebin(ciphertext) }
            if (bytebinAttempt.isSuccess) return@withContext bytebinAttempt
            errors.add("bb: ${conciseError(bytebinAttempt.exceptionOrNull())}")

            // 2. Secondary (r=pd): api.pastes.dev/post (Base64-URL text/plain)
            val pastesDevAttempt = runCatching { uploadToPastesDev(ciphertext) }
            if (pastesDevAttempt.isSuccess) return@withContext pastesDevAttempt
            errors.add("pd: ${conciseError(pastesDevAttempt.exceptionOrNull())}")

            // 3. Tertiary (r=tf): tmpfiles.org/api/v1/upload (multipart form-data)
            val tmpFilesAttempt = runCatching { uploadToTmpFiles(ciphertext) }
            if (tmpFilesAttempt.isSuccess) return@withContext tmpFilesAttempt
            errors.add("tf: ${conciseError(tmpFilesAttempt.exceptionOrNull())}")

            val detail = errors.joinToString(" • ")
            Result.failure(IllegalStateException("All relays failed ($detail)"))
        }

    suspend fun downloadEncryptedBlob(info: RelayLinkInfo): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = resolveRelayGetUrl(info)
                    ?: throw IllegalArgumentException("Unsupported relay identifier")
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    useCaches = false
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "application/octet-stream, text/plain, */*")
                }
                try {
                    val code = conn.responseCode
                    if (code == HttpURLConnection.HTTP_NOT_FOUND || code == 410) {
                        throw IllegalStateException("Encrypted relay blob expired or unavailable (HTTP $code).")
                    }
                    if (code !in 200..299) {
                        throw IllegalStateException("Relay returned HTTP $code")
                    }
                    val out = ByteArrayOutputStream()
                    conn.inputStream.use { input ->
                        val buffer = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_DOWNLOAD_BYTES) {
                                throw IllegalStateException("Encrypted payload exceeds 20 MB limit")
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                    unwrapEnvelopeBytes(out.toByteArray())
                } finally {
                    conn.disconnect()
                }
            }
        }

    internal fun unwrapEnvelopeBytes(rawBytes: ByteArray): ByteArray {
        if (SecretNoteCodec.isV2BinaryEnvelope(rawBytes)) {
            return rawBytes
        }
        val text = String(rawBytes, StandardCharsets.UTF_8).trim()
        val payloadB64 = when {
            text.startsWith("GD2B64:") -> text.removePrefix("GD2B64:").trim()
            else -> text
        }
        val decoded = SecretNoteCodec.base64UrlDecode(payloadB64)
        if (decoded != null && SecretNoteCodec.isV2BinaryEnvelope(decoded)) {
            return decoded
        }
        return rawBytes
    }

    fun buildRelayFragment(
        upload: RelayUploadResult,
        fragmentKey: String?
    ): String {
        val sb = StringBuilder()
        sb.append("b=").append(upload.blobId)
        sb.append("&r=").append(upload.relayCode)
        if (!fragmentKey.isNullOrEmpty()) {
            sb.append("&k=").append(fragmentKey)
        }
        return sb.toString()
    }

    internal fun resolveRelayGetUrl(info: RelayLinkInfo): String? {
        val safeId = info.blobId.trim()
        if (safeId.contains("..")) return null
        return when (info.relayCode.lowercase()) {
            "bb", "bytebin" -> {
                if (!SINGLE_SEGMENT_ID_REGEX.matches(safeId)) return null
                "$BYTEBIN_GET_PREFIX$safeId"
            }
            "pd", "pastesdev", "api.pastes.dev" -> {
                if (!SINGLE_SEGMENT_ID_REGEX.matches(safeId)) return null
                "$PASTESDEV_GET_PREFIX$safeId"
            }
            "tf", "tmpfiles", "tmpfiles.org" -> {
                if (!TMPFILES_PATH_REGEX.matches(safeId)) return null
                "$TMPFILES_DL_PREFIX$safeId"
            }
            "prs", "pasters", "paste.rs" -> {
                if (!SINGLE_SEGMENT_ID_REGEX.matches(safeId)) return null
                "$PASTERS_URL$safeId"
            }
            else -> null
        }
    }

    private fun uploadToBytebin(ciphertext: ByteArray): RelayUploadResult {
        val conn = (URL(BYTEBIN_POST_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            setFixedLengthStreamingMode(ciphertext.size)
            setRequestProperty("Content-Type", "application/octet-stream")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        return try {
            conn.outputStream.use { it.write(ciphertext); it.flush() }
            val code = conn.responseCode
            val body = readResponseBody(conn, code)
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            val key = JSONObject(body).optString("key", "").trim()
            if (!SINGLE_SEGMENT_ID_REGEX.matches(key)) {
                throw IllegalStateException("Invalid key")
            }
            RelayUploadResult(blobId = key, relayCode = "bb")
        } finally {
            conn.disconnect()
        }
    }

    private fun uploadToPastesDev(ciphertext: ByteArray): RelayUploadResult {
        val b64Bytes = SecretNoteCodec.base64UrlEncode(ciphertext).toByteArray(StandardCharsets.UTF_8)
        val conn = (URL(PASTESDEV_POST_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            setFixedLengthStreamingMode(b64Bytes.size)
            setRequestProperty("Content-Type", "text/plain; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        return try {
            conn.outputStream.use { it.write(b64Bytes); it.flush() }
            val code = conn.responseCode
            val body = readResponseBody(conn, code)
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            val key = JSONObject(body).optString("key", "").trim()
            if (!SINGLE_SEGMENT_ID_REGEX.matches(key)) {
                throw IllegalStateException("Invalid key")
            }
            RelayUploadResult(blobId = key, relayCode = "pd")
        } finally {
            conn.disconnect()
        }
    }

    private fun uploadToTmpFiles(ciphertext: ByteArray): RelayUploadResult {
        val boundary = "----GhostDropBoundary${UUID.randomUUID().toString().replace("-", "")}"
        val lineEnd = "\r\n"
        val prefix = (
            "--$boundary$lineEnd" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"drop.bin\"$lineEnd" +
                "Content-Type: application/octet-stream$lineEnd$lineEnd"
            ).toByteArray(StandardCharsets.UTF_8)
        val suffix = "$lineEnd--$boundary--$lineEnd".toByteArray(StandardCharsets.UTF_8)
        val totalLen = prefix.size + ciphertext.size + suffix.size

        val conn = (URL(TMPFILES_POST_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            setFixedLengthStreamingMode(totalLen)
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        return try {
            DataOutputStream(conn.outputStream).use { out ->
                out.write(prefix)
                out.write(ciphertext)
                out.write(suffix)
                out.flush()
            }
            val code = conn.responseCode
            val body = readResponseBody(conn, code)
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            val json = JSONObject(body)
            val dataUrl = json.optJSONObject("data")?.optString("url", "").orEmpty().trim()
            val pathPart = extractTmpFilesPath(dataUrl)
                ?: throw IllegalStateException("Invalid tmpfiles URL")
            RelayUploadResult(blobId = pathPart, relayCode = "tf")
        } finally {
            conn.disconnect()
        }
    }

    internal fun extractTmpFilesPath(rawUrl: String): String? {
        if (rawUrl.isBlank()) return null
        val cleaned = rawUrl.trim()
            .removePrefix("https://tmpfiles.org/dl/")
            .removePrefix("http://tmpfiles.org/dl/")
            .removePrefix("https://tmpfiles.org/")
            .removePrefix("http://tmpfiles.org/")
            .trimStart('/')
            .substringBefore('?')
            .substringBefore('#')
        if (cleaned.contains("..")) return null
        return cleaned.takeIf { TMPFILES_PATH_REGEX.matches(it) }
    }

    private fun readResponseBody(conn: HttpURLConnection, statusCode: Int): String {
        val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
        return stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
    }

    private fun conciseError(err: Throwable?): String {
        val msg = err?.message?.trim().orEmpty()
        return when {
            msg.isNotEmpty() -> msg.take(48)
            err != null -> err.javaClass.simpleName
            else -> "error"
        }
    }
}
