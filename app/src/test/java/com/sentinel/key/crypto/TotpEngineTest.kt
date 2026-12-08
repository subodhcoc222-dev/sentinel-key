package com.sentinel.key.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TotpEngineTest {

    // RFC-6238 Appendix B SHA-1 test secret ("12345678901234567890" = 20 bytes)
    private val rfc6238SecretBytes = "12345678901234567890".toByteArray(Charsets.US_ASCII)

    @Test
    fun rfc6238_sha1_8digit_testVectors() {
        assertEquals("94287082", TotpEngine.generateCode(rfc6238SecretBytes, epochSeconds = 59L, digits = 8))
        assertEquals("07081804", TotpEngine.generateCode(rfc6238SecretBytes, epochSeconds = 1111111109L, digits = 8))
        assertEquals("14050471", TotpEngine.generateCode(rfc6238SecretBytes, epochSeconds = 1111111111L, digits = 8))
        assertEquals("89005924", TotpEngine.generateCode(rfc6238SecretBytes, epochSeconds = 1234567890L, digits = 8))
        assertEquals("69279037", TotpEngine.generateCode(rfc6238SecretBytes, epochSeconds = 2000000000L, digits = 8))
        assertEquals("65353130", TotpEngine.generateCode(rfc6238SecretBytes, epochSeconds = 20000000000L, digits = 8))
    }

    @Test
    fun rfc6238_sha1_6digit_zeroPadded() {
        assertEquals("287082", TotpEngine.generateCode(rfc6238SecretBytes, epochSeconds = 59L, digits = 6))
        assertEquals("081804", TotpEngine.generateCode(rfc6238SecretBytes, epochSeconds = 1111111109L, digits = 6))
        assertEquals("050471", TotpEngine.generateCode(rfc6238SecretBytes, epochSeconds = 1111111111L, digits = 6))
        assertEquals("005924", TotpEngine.generateCode(rfc6238SecretBytes, epochSeconds = 1234567890L, digits = 6))
    }

    @Test
    fun base32_roundTrip_and_tolerantParsing() {
        val encoded = TotpEngine.encodeBase32(rfc6238SecretBytes)
        assertEquals(32, encoded.length)
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", encoded)
        assertTrue(TotpEngine.isValid20ByteSecret(encoded))

        val messy = "gezd gnbv-gy3t qojq GEZD GNBV GY3T QOJQ===="
        val decoded = TotpEngine.decodeBase32(messy)
        assertArrayEquals(rfc6238SecretBytes, decoded)
        assertTrue(TotpEngine.isValid20ByteSecret(messy))
    }

    @Test
    fun base32_rejectsInvalidLengthOrCharacters() {
        assertFalse(TotpEngine.isValid20ByteSecret("INVALID!CHARS"))
        assertFalse(TotpEngine.isValid20ByteSecret("GEZDGNBV")) // Too short (5 bytes, not 20)
        assertFalse(TotpEngine.isValid20ByteSecret(""))
    }

    @Test
    fun otpAuthUri_parsesSentinelAndWakeLockContracts() {
        val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"

        val sentinelUri = "otpauth://totp/SENTINEL:Admin?secret=$secret&issuer=SENTINEL"
        val parsedSentinel = TotpEngine.parseOtpAuthUri(sentinelUri)
        assertNotNull(parsedSentinel)
        assertEquals("SENTINEL", parsedSentinel!!.issuer)
        assertEquals(secret, parsedSentinel.secretBase32)

        val wakeLockUri = "otpauth://totp/WakeLock:Master?secret=${secret.lowercase()}&issuer=WakeLock"
        val parsedWakeLock = TotpEngine.parseOtpAuthUri(wakeLockUri)
        assertNotNull(parsedWakeLock)
        assertEquals("WakeLock", parsedWakeLock!!.issuer)
        assertEquals(secret, parsedWakeLock.secretBase32)

        assertNull(TotpEngine.parseOtpAuthUri("https://example.com"))
    }

    @Test
    fun wakeLockProximityTag_isDeterministicAnd8Bytes() {
        val tagA = TotpEngine.computeWakeLockProximityTag(rfc6238SecretBytes, timeStep = 59000000L)
        val tagB = TotpEngine.computeWakeLockProximityTag(rfc6238SecretBytes, timeStep = 59000000L)
        val tagNext = TotpEngine.computeWakeLockProximityTag(rfc6238SecretBytes, timeStep = 59000001L)

        assertEquals(8, tagA.size)
        assertTrue(TotpEngine.constantTimeEquals(tagA, tagB))
        assertFalse(TotpEngine.constantTimeEquals(tagA, tagNext))
    }
}
