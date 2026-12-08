package com.sentinel.key.crypto

import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

data class ParsedOtpAuth(
    val label: String,
    val issuer: String,
    val secretBase32: String,
    val periodSeconds: Long = 30L,
    val digits: Int = 6
)

object TotpEngine {

    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val HMAC_SHA1 = "HmacSHA1"
    private const val HMAC_SHA256 = "HmacSHA256"
    private const val DEFAULT_PERIOD_SECONDS = 30L
    private const val DEFAULT_DIGITS = 6
    private const val EXPECTED_SECRET_BYTES = 20

    private val base32Lookup = IntArray(128) { -1 }.apply {
        for (i in BASE32_ALPHABET.indices) {
            this[BASE32_ALPHABET[i].code] = i
        }
    }

    /**
     * Strips whitespace, hyphens, and optional '=' padding, and uppercases the input.
     */
    fun normalizeBase32(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch.isWhitespace() || ch == '-' || ch == '=') continue
            sb.append(ch.uppercaseChar())
        }
        return sb.toString()
    }

    /**
     * Decodes an RFC-4648 Base32 string (tolerant of whitespace, lowercase, hyphens, and '=' padding).
     * Throws IllegalArgumentException on malformed characters or empty input.
     */
    fun decodeBase32(input: String): ByteArray {
        val clean = normalizeBase32(input)
        require(clean.isNotEmpty()) { "Base32 secret is empty" }

        val out = ByteArray((clean.length * 5) / 8)
        var buffer = 0
        var bitsLeft = 0
        var outIndex = 0

        for (ch in clean) {
            val code = ch.code
            val value = if (code in base32Lookup.indices) base32Lookup[code] else -1
            require(value >= 0) { "Invalid Base32 character: '$ch'" }

            buffer = (buffer shl 5) or value
            bitsLeft += 5

            if (bitsLeft >= 8) {
                bitsLeft -= 8
                if (outIndex < out.size) {
                    out[outIndex++] = ((buffer shr bitsLeft) and 0xFF).toByte()
                }
            }
        }

        return if (outIndex == out.size) out else out.copyOf(outIndex)
    }

    /**
     * Encodes raw bytes into canonical uppercase RFC-4648 Base32 without padding.
     */
    fun encodeBase32(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder((bytes.size * 8 + 4) / 5)
        var buffer = 0
        var bitsLeft = 0

        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                bitsLeft -= 5
                sb.append(BASE32_ALPHABET[(buffer shr bitsLeft) and 0x1F])
            }
        }
        if (bitsLeft > 0) {
            sb.append(BASE32_ALPHABET[(buffer shl (5 - bitsLeft)) and 0x1F])
        }
        return sb.toString()
    }

    /**
     * Validates that a Base32 secret decodes cleanly to the exact 20-byte (160-bit) secret
     * required by SENTINEL V6.62 and WakeLock.
     */
    fun isValid20ByteSecret(base32: String): Boolean {
        return try {
            decodeBase32(base32).size == EXPECTED_SECRET_BYTES
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    fun currentStep(
        epochMillis: Long = System.currentTimeMillis(),
        periodSeconds: Long = DEFAULT_PERIOD_SECONDS
    ): Long {
        val epochSeconds = epochMillis / 1000L
        return Math.floorDiv(epochSeconds, periodSeconds)
    }

    fun remainingSeconds(
        epochMillis: Long = System.currentTimeMillis(),
        periodSeconds: Long = DEFAULT_PERIOD_SECONDS
    ): Int {
        val epochSeconds = epochMillis / 1000L
        val elapsed = Math.floorMod(epochSeconds, periodSeconds)
        return (periodSeconds - elapsed).toInt()
    }

    /**
     * Generates a standard RFC-6238 HMAC-SHA1 TOTP code.
     */
    fun generateCode(
        secretBytes: ByteArray,
        epochSeconds: Long = System.currentTimeMillis() / 1000L,
        periodSeconds: Long = DEFAULT_PERIOD_SECONDS,
        digits: Int = DEFAULT_DIGITS
    ): String {
        require(secretBytes.isNotEmpty()) { "Secret key must not be empty" }
        require(digits in 6..8) { "TOTP digits must be between 6 and 8" }

        val timeStep = Math.floorDiv(epochSeconds, periodSeconds)
        return generateHotp(secretBytes, timeStep, digits)
    }

    fun generateCodeFromBase32(
        secretBase32: String,
        epochMillis: Long = System.currentTimeMillis(),
        periodSeconds: Long = DEFAULT_PERIOD_SECONDS,
        digits: Int = DEFAULT_DIGITS
    ): String {
        val secretBytes = decodeBase32(secretBase32)
        return generateCode(
            secretBytes = secretBytes,
            epochSeconds = epochMillis / 1000L,
            periodSeconds = periodSeconds,
            digits = digits
        )
    }

    fun generateHotp(
        secretBytes: ByteArray,
        counter: Long,
        digits: Int = DEFAULT_DIGITS
    ): String {
        val counterBytes = ByteBuffer.allocate(8).putLong(counter).array()
        val mac = Mac.getInstance(HMAC_SHA1)
        mac.init(SecretKeySpec(secretBytes, HMAC_SHA1))
        val hash = mac.doFinal(counterBytes)

        val offset = hash[hash.lastIndex].toInt() and 0x0F
        val binary =
            ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)

        val modulo = 10.0.pow(digits).toInt()
        val otp = binary % modulo
        return otp.toString().padStart(digits, '0')
    }

    /**
     * Formats a 6-digit code as "123 456" for rapid visual verification.
     */
    fun formatSixDigit(code: String): String {
        return if (code.length == 6) {
            "${code.substring(0, 3)} ${code.substring(3, 6)}"
        } else {
            code
        }
    }

    /**
     * Parses otpauth://totp/... URIs cleanly on pure JVM (no Android Uri dependency).
     */
    fun parseOtpAuthUri(rawUri: String): ParsedOtpAuth? {
        val trimmed = rawUri.trim()
        if (!trimmed.startsWith("otpauth://totp/", ignoreCase = true)) {
            return null
        }

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return null
        }

        val rawQuery = uri.rawQuery ?: return null
        val params = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = URLDecoder.decode(pair.substring(0, idx), Charsets.UTF_8.name()).lowercase()
            val value = URLDecoder.decode(pair.substring(idx + 1), Charsets.UTF_8.name())
            params[key] = value
        }

        val rawSecret = params["secret"] ?: return null
        val normalizedSecret = normalizeBase32(rawSecret)
        if (!isValid20ByteSecret(normalizedSecret)) {
            return null
        }

        val label = (uri.rawPath ?: "")
            .removePrefix("/")
            .let { URLDecoder.decode(it, Charsets.UTF_8.name()) }
            .trim()

        val issuerFromParam = params["issuer"]?.trim().orEmpty()
        val issuerFromLabel = label.substringBefore(':', missingDelimiterValue = "").trim()
        val issuer = issuerFromParam.ifEmpty { issuerFromLabel }

        val period = params["period"]?.toLongOrNull() ?: DEFAULT_PERIOD_SECONDS
        val digits = params["digits"]?.toIntOrNull() ?: DEFAULT_DIGITS
        if (period != DEFAULT_PERIOD_SECONDS || digits != DEFAULT_DIGITS) {
            return null
        }

        val algorithm = params["algorithm"]?.uppercase()
        if (algorithm != null && algorithm != "SHA1") {
            return null
        }

        return ParsedOtpAuth(
            label = label,
            issuer = issuer,
            secretBase32 = normalizedSecret,
            periodSeconds = period,
            digits = digits
        )
    }

    /**
     * Computes the exact 8-byte WakeLock BLE Proximity authentication tag:
     * First 8 bytes of HMAC-SHA256(key = raw20ByteWakeLockSecret, message = "WL_PROX_V1:" + timeStep).
     */
    fun computeWakeLockProximityTag(secretBytes: ByteArray, timeStep: Long): ByteArray {
        val message = "WL_PROX_V1:$timeStep".toByteArray(Charsets.UTF_8)
        val mac = Mac.getInstance(HMAC_SHA256)
        mac.init(SecretKeySpec(secretBytes, HMAC_SHA256))
        val fullHash = mac.doFinal(message)
        return fullHash.copyOf(8)
    }

    /**
     * Constant-time byte array comparison to prevent timing side channels.
     */
    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        return MessageDigest.isEqual(a, b)
    }
}
