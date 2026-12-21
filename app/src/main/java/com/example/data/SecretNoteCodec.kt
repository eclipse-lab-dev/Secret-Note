package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Legacy v1 text-only payload model:
 * { "m": "<message or xor-ciphered message>", "p": <true|false>, "v": "<xor VALID_CHECK or empty>" }
 */
data class SecretPayload(
    val message: String,
    val isPasswordProtected: Boolean,
    val validator: String
)

data class VaultMediaItem(
    val mime: String,
    val name: String,
    val dataBase64: String
) {
    fun decodeBytes(): ByteArray? = SecretNoteCodec.standardBase64Decode(dataBase64)
}

data class VaultNoteBundle(
    val version: Int = 2,
    val text: String,
    val createdAt: Long = System.currentTimeMillis(),
    val expireHours: Int = 24,
    val blurDefault: Boolean = true,
    val media: List<VaultMediaItem> = emptyList()
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (expireHours <= 0) return false
        val expiresAt = createdAt + expireHours.toLong() * 3_600_000L
        return nowMs > expiresAt
    }

    fun expiresAtMs(): Long? {
        if (expireHours <= 0) return null
        return createdAt + expireHours.toLong() * 3_600_000L
    }
}

data class RelayLinkInfo(
    val blobId: String,
    val relayCode: String,
    val fragmentKey: String?
)

sealed interface ParsedVaultInput {
    data class V1(val payload: SecretPayload) : ParsedVaultInput
    data class V2Inline(val envelopeBytes: ByteArray) : ParsedVaultInput
    data class RelayBlob(val info: RelayLinkInfo) : ParsedVaultInput
    data object Invalid : ParsedVaultInput
}

sealed interface DecryptV2Result {
    data class Success(val bundle: VaultNoteBundle, val wasPasswordProtected: Boolean) : DecryptV2Result
    data object PasswordRequired : DecryptV2Result
    data object WrongPassword : DecryptV2Result
    data object Expired : DecryptV2Result
    data object InvalidFormat : DecryptV2Result
}

sealed interface DecodeLinkResult {
    data class Success(val payload: SecretPayload) : DecodeLinkResult
    data object Invalid : DecodeLinkResult
}

sealed interface UnlockResult {
    data class Unlocked(val plaintext: String) : UnlockResult
    data object WrongPassword : UnlockResult
}

object SecretNoteCodec {
    private const val VALID_SENTINEL = "VALID_CHECK"
    private const val BASE64_URL_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private const val BASE64_STD_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    // v2 Binary AES-256-GCM Envelope Constants ("GD2\x01" primary, "VN2\x01" backward compatible)
    private val MAGIC_GD2 = byteArrayOf(0x47, 0x44, 0x32, 0x01) // "GD2\x01"
    private val MAGIC_VN2 = byteArrayOf(0x56, 0x4E, 0x32, 0x01) // "VN2\x01"
    const val MODE_PASSWORD: Byte = 0x00
    const val MODE_FRAGMENT_KEY: Byte = 0x01
    const val MODE_OPEN_DIRECT: Byte = 0x02

    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val PBKDF2_ITERATIONS = 100_000
    private const val AES_KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val HEADER_LEN = 4 + 1 + SALT_LEN + IV_LEN // 33 bytes
    private const val DEFAULT_OPEN_KEY_GD2 = "GHOSTDROP_OPEN_KEY_V2"
    private const val DEFAULT_OPEN_KEY_VN2 = "VAULTNOTE_OPEN_KEY_V2"

    const val DEFAULT_APP_BASE_URL = "ghostdrop://open"

    private val secureRandom = SecureRandom()

    // =========================================================================
    // v2 Zero-Knowledge AES-256-GCM + GZIP Binary Bundle Codec
    // =========================================================================

    fun generateRandomKeyToken(): String {
        val raw = ByteArray(24)
        secureRandom.nextBytes(raw)
        return base64UrlEncode(raw)
    }

    /**
     * Encrypts a [VaultNoteBundle] into an opaque AES-256-GCM binary envelope:
     * [MAGIC(4) | MODE(1) | SALT(16) | IV(12) | AES_GCM_CIPHERTEXT+TAG]
     * where plaintext is GZIP-compressed JSON. Zero image headers leak.
     */
    fun encryptV2Bundle(
        bundle: VaultNoteBundle,
        password: String,
        fragmentKey: String? = null
    ): ByteArray {
        val (mode, secret) = when {
            password.isNotEmpty() -> MODE_PASSWORD to password
            !fragmentKey.isNullOrEmpty() -> MODE_FRAGMENT_KEY to fragmentKey
            else -> MODE_OPEN_DIRECT to DEFAULT_OPEN_KEY_GD2
        }

        val jsonBytes = serializeBundleJson(bundle).toByteArray(StandardCharsets.UTF_8)
        val gzipBytes = gzipCompress(jsonBytes)

        val salt = ByteArray(SALT_LEN).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { secureRandom.nextBytes(it) }

        val aesKey = deriveAesKey(secret, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(gzipBytes)

        val out = ByteArray(HEADER_LEN + ciphertext.size)
        System.arraycopy(MAGIC_GD2, 0, out, 0, 4)
        out[4] = mode
        System.arraycopy(salt, 0, out, 5, SALT_LEN)
        System.arraycopy(iv, 0, out, 5 + SALT_LEN, IV_LEN)
        System.arraycopy(ciphertext, 0, out, HEADER_LEN, ciphertext.size)
        return out
    }

    fun encodeV2InlineFragment(
        bundle: VaultNoteBundle,
        password: String
    ): String {
        val bytes = encryptV2Bundle(bundle, password = password, fragmentKey = null)
        return "v2=${base64UrlEncode(bytes)}"
    }

    fun buildV2ShareLink(baseUrl: String, fragmentBody: String): String {
        val cleanBase = baseUrl.trim().substringBefore('#')
        val cleanFrag = fragmentBody.removePrefix("#")
        return if (cleanBase.isEmpty()) {
            "#$cleanFrag"
        } else {
            "$cleanBase#$cleanFrag"
        }
    }

    private fun matchesMagic(bytes: ByteArray, magic: ByteArray): Boolean =
        bytes[0] == magic[0] &&
            bytes[1] == magic[1] &&
            bytes[2] == magic[2] &&
            bytes[3] == magic[3]

    fun isV2BinaryEnvelope(bytes: ByteArray): Boolean {
        if (bytes.size <= HEADER_LEN + 16) return false
        return matchesMagic(bytes, MAGIC_GD2) || matchesMagic(bytes, MAGIC_VN2)
    }

    fun requiresPasswordPrompt(envelopeBytes: ByteArray): Boolean {
        if (!isV2BinaryEnvelope(envelopeBytes)) return false
        return envelopeBytes[4] == MODE_PASSWORD
    }

    fun decryptV2Envelope(
        envelopeBytes: ByteArray,
        passwordOrKey: String?,
        nowMs: Long = System.currentTimeMillis()
    ): DecryptV2Result {
        if (!isV2BinaryEnvelope(envelopeBytes)) return DecryptV2Result.InvalidFormat
        val isLegacyVn2 = matchesMagic(envelopeBytes, MAGIC_VN2)
        val mode = envelopeBytes[4]
        val salt = envelopeBytes.copyOfRange(5, 5 + SALT_LEN)
        val iv = envelopeBytes.copyOfRange(5 + SALT_LEN, HEADER_LEN)
        val ciphertext = envelopeBytes.copyOfRange(HEADER_LEN, envelopeBytes.size)

        val secret = when (mode) {
            MODE_PASSWORD -> {
                if (passwordOrKey.isNullOrEmpty()) return DecryptV2Result.PasswordRequired
                passwordOrKey
            }
            MODE_FRAGMENT_KEY -> {
                if (passwordOrKey.isNullOrEmpty()) return DecryptV2Result.PasswordRequired
                passwordOrKey
            }
            MODE_OPEN_DIRECT -> if (isLegacyVn2) DEFAULT_OPEN_KEY_VN2 else DEFAULT_OPEN_KEY_GD2
            else -> return DecryptV2Result.InvalidFormat
        }

        val plainBytes = try {
            val aesKey = deriveAesKey(secret, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(ciphertext)
        } catch (_: Exception) {
            return if (mode == MODE_PASSWORD) DecryptV2Result.WrongPassword else DecryptV2Result.InvalidFormat
        }

        val jsonText = try {
            if (plainBytes.size >= 2 && plainBytes[0] == 0x1F.toByte() && plainBytes[1] == 0x8B.toByte()) {
                String(gzipDecompress(plainBytes), StandardCharsets.UTF_8)
            } else {
                String(plainBytes, StandardCharsets.UTF_8)
            }
        } catch (_: Exception) {
            return DecryptV2Result.InvalidFormat
        }

        val bundle = parseBundleJson(jsonText) ?: return DecryptV2Result.InvalidFormat
        if (bundle.isExpired(nowMs)) {
            return DecryptV2Result.Expired
        }

        return DecryptV2Result.Success(
            bundle = bundle,
            wasPasswordProtected = (mode == MODE_PASSWORD)
        )
    }

    /**
     * Inspects any pasted link, WhatsApp share text, deep link, or fragment to determine
     * whether it is a #b= relay bundle, #v2= inline AES-GCM note, or legacy #v1 / #eyJt note.
     */
    fun inspectInput(rawInput: String): ParsedVaultInput {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ParsedVaultInput.Invalid

        // Extract fragment if a URL exists inside WhatsApp share text
        val fragmentPart = extractFragmentOrBody(trimmed)

        // 1. Check for relay blob link: b=<blob_id>&r=<relay>(&k=<key>)
        parseRelayQuery(fragmentPart)?.let { relayInfo ->
            return ParsedVaultInput.RelayBlob(relayInfo)
        }

        // 2. Check for inline v2 AES-GCM fragment: v2=<base64url>
        val v2Match = Regex("(?:^|[#?&])v2=([A-Za-z0-9_-]{16,})").find(fragmentPart)
            ?: Regex("(?:^|[#?&])v2=([A-Za-z0-9_-]{16,})").find(trimmed)
        if (v2Match != null) {
            val token = v2Match.groupValues[1]
            val bytes = base64UrlDecode(token)
            if (bytes != null && isV2BinaryEnvelope(bytes)) {
                return ParsedVaultInput.V2Inline(bytes)
            }
        }

        // Check if user pasted a raw v2 base64url token starting with "Vk4y" ("VN2")
        val singleToken = fragmentPart.replace("\\s+".toRegex(), "")
        if (Regex("^[A-Za-z0-9_-]{32,}$").matches(singleToken)) {
            val maybeBytes = base64UrlDecode(singleToken)
            if (maybeBytes != null && isV2BinaryEnvelope(maybeBytes)) {
                return ParsedVaultInput.V2Inline(maybeBytes)
            }
        }

        // 3. Check for v1=... or legacy #eyJt...
        val v1Input = if (fragmentPart.startsWith("v1=")) {
            "#" + fragmentPart.removePrefix("v1=")
        } else {
            trimmed
        }
        return when (val v1Result = decodeLink(v1Input)) {
            is DecodeLinkResult.Success -> ParsedVaultInput.V1(v1Result.payload)
            is DecodeLinkResult.Invalid -> ParsedVaultInput.Invalid
        }
    }

    private fun extractFragmentOrBody(input: String): String {
        val hashIndex = input.lastIndexOf('#')
        if (hashIndex >= 0 && hashIndex + 1 < input.length) {
            return input.substring(hashIndex + 1).trim()
        }
        return input
    }

    private fun parseRelayQuery(fragmentOrText: String): RelayLinkInfo? {
        // Handle full text pasted from WhatsApp where trailing lines/whitespace may exist
        val candidate = fragmentOrText
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.contains("b=") && (it.contains("r=") || it.startsWith("b=")) }
            ?: if (fragmentOrText.contains("b=")) fragmentOrText else return null

        val afterHash = if (candidate.contains('#')) candidate.substringAfterLast('#') else candidate
        val params = LinkedHashMap<String, String>()
        afterHash.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = pair.substring(0, idx).trim()
                val value = pair.substring(idx + 1).trim()
                    .trimEnd('.', ',', ';', ')', ']', '!')
                params[key] = value
            }
        }
        val blobId = params["b"]?.takeIf { candidateId ->
            !candidateId.contains("..") && (
                Regex("^[A-Za-z0-9_-]{3,64}$").matches(candidateId) ||
                    Regex("^[A-Za-z0-9_-]{3,32}/[A-Za-z0-9._-]{1,64}$").matches(candidateId)
                )
        } ?: return null
        val relayCode = params["r"]?.ifBlank { "bb" } ?: "bb"
        val fragKey = params["k"]?.takeIf { it.isNotBlank() }
        return RelayLinkInfo(blobId = blobId, relayCode = relayCode, fragmentKey = fragKey)
    }

    private fun deriveAesKey(secret: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(secret.toCharArray(), salt, PBKDF2_ITERATIONS, AES_KEY_BITS)
        return try {
            val encoded = factory.generateSecret(spec).encoded
            SecretKeySpec(encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun gzipCompress(data: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(data) }
        return bos.toByteArray()
    }

    private fun gzipDecompress(compressed: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
            val buffer = ByteArray(8192)
            while (true) {
                val n = gzip.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
        }
        return out.toByteArray()
    }

    internal fun serializeBundleJson(bundle: VaultNoteBundle): String {
        val root = JSONObject()
        root.put("v", bundle.version)
        root.put("t", bundle.text)
        root.put("createdAt", bundle.createdAt)
        root.put("expireHours", bundle.expireHours)
        root.put("blurDefault", bundle.blurDefault)
        val mediaArray = JSONArray()
        bundle.media.forEach { item ->
            val itemObj = JSONObject()
            itemObj.put("mime", item.mime)
            itemObj.put("name", item.name)
            itemObj.put("data", item.dataBase64)
            mediaArray.put(itemObj)
        }
        root.put("media", mediaArray)
        return root.toString()
    }

    internal fun parseBundleJson(jsonText: String): VaultNoteBundle? {
        return try {
            val obj = JSONObject(jsonText)
            val version = obj.optInt("v", 2)
            val text = obj.optString("t", "")
            val createdAt = obj.optLong("createdAt", 0L)
            val expireHours = obj.optInt("expireHours", 0)
            val blurDefault = obj.optBoolean("blurDefault", true)
            val mediaArray = obj.optJSONArray("media")
            val mediaList = ArrayList<VaultMediaItem>()
            if (mediaArray != null) {
                for (i in 0 until mediaArray.length()) {
                    val m = mediaArray.optJSONObject(i) ?: continue
                    val mime = m.optString("mime", "image/webp")
                    val name = m.optString("name", "img_${i + 1}.webp")
                    val data = m.optString("data", "")
                    if (data.isNotEmpty()) {
                        mediaList.add(VaultMediaItem(mime = mime, name = name, dataBase64 = data))
                    }
                }
            }
            VaultNoteBundle(
                version = version,
                text = text,
                createdAt = createdAt,
                expireHours = expireHours,
                blurDefault = blurDefault,
                media = mediaList
            )
        } catch (_: Exception) {
            null
        }
    }

    // =========================================================================
    // Legacy v1 XOR + Base64URL Codec (100% Backward Compatible)
    // =========================================================================

    fun xorCipher(text: String, password: String): String {
        if (password.isEmpty()) return text
        val result = StringBuilder(text.length)
        for (i in text.indices) {
            val xored = text[i].code xor password[i % password.length].code
            result.append(xored.toChar())
        }
        return result.toString()
    }

    fun encodePayload(message: String, password: String): String {
        val hasPass = password.isNotEmpty()
        val payload = SecretPayload(
            message = if (hasPass) xorCipher(message, password) else message,
            isPasswordProtected = hasPass,
            validator = if (hasPass) xorCipher(VALID_SENTINEL, password) else ""
        )
        val json = serializePayloadJson(payload)
        val utf8Bytes = json.toByteArray(StandardCharsets.UTF_8)
        return base64UrlEncode(utf8Bytes)
    }

    fun buildShareLink(baseUrl: String, encodedPayload: String): String {
        val cleanBase = baseUrl.trim().substringBefore('#')
        return if (cleanBase.isEmpty()) {
            "#$encodedPayload"
        } else {
            "$cleanBase#$encodedPayload"
        }
    }

    fun extractEncodedPayload(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        val v1Match = Regex("#v1=([A-Za-z0-9_-]{8,})").findAll(trimmed).lastOrNull()
        if (v1Match != null) {
            return v1Match.groupValues[1]
        }

        val hashRegex = Regex("#([A-Za-z0-9_-]{8,})")
        val hashMatch = hashRegex.findAll(trimmed).lastOrNull()
        if (hashMatch != null) {
            return hashMatch.groupValues[1]
        }

        val tokenRegex = Regex("^[A-Za-z0-9_-]{8,}$")
        val singleToken = trimmed.replace("\\s+".toRegex(), "")
        if (tokenRegex.matches(singleToken)) {
            return singleToken
        }
        return null
    }

    fun decodeLink(rawInput: String): DecodeLinkResult {
        val encoded = extractEncodedPayload(rawInput) ?: return DecodeLinkResult.Invalid
        return try {
            val bytes = base64UrlDecode(encoded) ?: return DecodeLinkResult.Invalid
            val json = String(bytes, StandardCharsets.UTF_8)
            val payload = parsePayloadJson(json) ?: return DecodeLinkResult.Invalid
            DecodeLinkResult.Success(payload)
        } catch (_: Exception) {
            DecodeLinkResult.Invalid
        }
    }

    fun unlock(payload: SecretPayload, password: String): UnlockResult {
        if (!payload.isPasswordProtected) {
            return UnlockResult.Unlocked(payload.message)
        }
        if (password.isEmpty()) {
            return UnlockResult.WrongPassword
        }
        val check = xorCipher(payload.validator, password)
        return if (check == VALID_SENTINEL) {
            UnlockResult.Unlocked(xorCipher(payload.message, password))
        } else {
            UnlockResult.WrongPassword
        }
    }

    // --- Pure Kotlin RFC 4648 Base64URL & Standard Base64 ---

    internal fun base64UrlEncode(input: ByteArray): String =
        encodeBase64WithAlphabet(input, BASE64_URL_ALPHABET, pad = false)

    internal fun standardBase64Encode(input: ByteArray): String =
        encodeBase64WithAlphabet(input, BASE64_STD_ALPHABET, pad = true)

    private fun encodeBase64WithAlphabet(input: ByteArray, alphabet: String, pad: Boolean): String {
        val out = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val hasB1 = i + 1 < input.size
            val hasB2 = i + 2 < input.size
            val b1 = if (hasB1) input[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) input[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(alphabet[(triple ushr 18) and 0x3F])
            out.append(alphabet[(triple ushr 12) and 0x3F])
            if (hasB1) out.append(alphabet[(triple ushr 6) and 0x3F]) else if (pad) out.append('=')
            if (hasB2) out.append(alphabet[triple and 0x3F]) else if (pad) out.append('=')
            i += 3
        }
        return out.toString()
    }

    internal fun standardBase64Decode(input: String): ByteArray? = base64UrlDecode(input)

    internal fun base64UrlDecode(input: String): ByteArray? {
        val clean = input.trim().replace("\\s+".toRegex(), "").trimEnd('=')
        if (clean.isEmpty() || clean.length % 4 == 1) return null

        val out = ByteArray((clean.length * 3) / 4)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = decodeBase64Char(clean[i])
            val c1 = decodeBase64Char(clean[i + 1])
            if (c0 < 0 || c1 < 0) return null

            val hasC2 = i + 2 < clean.length
            val hasC3 = i + 3 < clean.length
            val c2 = if (hasC2) decodeBase64Char(clean[i + 2]) else 0
            val c3 = if (hasC3) decodeBase64Char(clean[i + 3]) else 0
            if (c2 < 0 || c3 < 0) return null

            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (hasC2 && outIdx < out.size) {
                out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            }
            if (hasC3 && outIdx < out.size) {
                out[outIdx++] = (triple and 0xFF).toByte()
            }
            i += 4
        }
        return out
    }

    private fun decodeBase64Char(ch: Char): Int = when (ch) {
        in 'A'..'Z' -> ch - 'A'
        in 'a'..'z' -> ch - 'a' + 26
        in '0'..'9' -> ch - '0' + 52
        '-', '+' -> 62
        '_', '/' -> 63
        else -> -1
    }

    private fun serializePayloadJson(payload: SecretPayload): String {
        val sb = StringBuilder()
        sb.append("{\"m\":")
        appendJsonString(sb, payload.message)
        sb.append(",\"p\":")
        sb.append(if (payload.isPasswordProtected) "true" else "false")
        sb.append(",\"v\":")
        appendJsonString(sb, payload.validator)
        sb.append('}')
        return sb.toString()
    }

    private fun appendJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u")
                        sb.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private fun parsePayloadJson(json: String): SecretPayload? {
        val parser = SimpleJsonObjectParser(json)
        val map = parser.parseObject() ?: return null
        val m = map["m"] as? String ?: return null
        val p = (map["p"] as? Boolean) ?: false
        val v = (map["v"] as? String) ?: ""
        return SecretPayload(message = m, isPasswordProtected = p, validator = v)
    }

    private class SimpleJsonObjectParser(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?>? {
            skipWhitespace()
            if (pos >= src.length || src[pos] != '{') return null
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWhitespace()
                val key = parseString() ?: return null
                skipWhitespace()
                if (pos >= src.length || src[pos] != ':') return null
                pos++
                skipWhitespace()
                val value = parseValue() ?: return null
                map[key] = value
                skipWhitespace()
                if (pos >= src.length) return null
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun parseValue(): Any? {
            if (pos >= src.length) return null
            return when (src[pos]) {
                '"' -> parseString()
                't' -> if (src.startsWith("true", pos)) { pos += 4; true } else null
                'f' -> if (src.startsWith("false", pos)) { pos += 5; false } else null
                'n' -> if (src.startsWith("null", pos)) { pos += 4; "" } else null
                else -> null
            }
        }

        private fun parseString(): String? {
            if (pos >= src.length || src[pos] != '"') return null
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) return null
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) return null
                                val hex = src.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}
