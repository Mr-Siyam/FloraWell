package com.example.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException
import java.util.Base64

class BackupCryptoTest {

    private val jvmCodec = object : Base64Codec {
        override fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
        override fun decode(encoded: String): ByteArray = Base64.getDecoder().decode(encoded)
    }

    @Test
    fun `default PBKDF2 iterations is at least 600000 and new round trip succeeds`() {
        assertTrue(PassphraseCrypto.DEFAULT_PBKDF2_ITERATIONS >= 600_000)
        val iterations = PassphraseCrypto.DEFAULT_PBKDF2_ITERATIONS
        val salt = PassphraseCrypto.generateSaltBase64(jvmCodec)
        val key = PassphraseCrypto.derivePassphraseKey("botanical-garden-passphrase", salt, iterations, jvmCodec)
        val plaintext = """{"dateKey":"2026-12-04","privateNote":"Evening walk & tea","bbtCelsius":36.68}"""

        val envelope = PassphraseCrypto.encryptWithPassphraseKey(plaintext, key, salt, iterations, jvmCodec)
        val restored = PassphraseCrypto.decryptWithPassphraseKey(envelope.ciphertextBase64, envelope.ivBase64, key, jvmCodec)

        assertEquals(plaintext, restored)
        assertEquals(salt, envelope.saltBase64)
        assertEquals(iterations, envelope.kdfIterations)
        assertNotEquals(plaintext, envelope.ciphertextBase64)
    }

    @Test
    fun `legacy 100000-iteration backup remains readable using stored kdfIterations alongside 310000 backups`() {
        val legacySalt = PassphraseCrypto.generateSaltBase64(jvmCodec)
        val legacyKey = PassphraseCrypto.derivePassphraseKey("shared-recovery-passphrase", legacySalt, 100_000, jvmCodec)
        val legacyPayload = """{"dateKey":"2025-06-01","flowLevel":"MEDIUM"}"""
        val legacyEnvelope = PassphraseCrypto.encryptWithPassphraseKey(legacyPayload, legacyKey, legacySalt, 100_000, jvmCodec)

        val derivedFromStoredCount = PassphraseCrypto.derivePassphraseKey(
            "shared-recovery-passphrase",
            legacyEnvelope.saltBase64,
            legacyEnvelope.kdfIterations,
            jvmCodec
        )
        assertEquals(
            legacyPayload,
            PassphraseCrypto.decryptWithPassphraseKey(
                legacyEnvelope.ciphertextBase64,
                legacyEnvelope.ivBase64,
                derivedFromStoredCount,
                jvmCodec
            )
        )
    }

    @Test(expected = GeneralSecurityException::class)
    fun `wrong passphrase fails sentinel check and throws GeneralSecurityException on decrypt`() {
        val salt = PassphraseCrypto.generateSaltBase64(jvmCodec)
        val iterations = PassphraseCrypto.DEFAULT_PBKDF2_ITERATIONS
        val correctKey = PassphraseCrypto.derivePassphraseKey("correct-horse-battery", salt, iterations, jvmCodec)
        val wrongKey = PassphraseCrypto.derivePassphraseKey("wrong-passphrase-1234", salt, iterations, jvmCodec)

        val sentinel = PassphraseCrypto.createKeyCheckSentinel(correctKey, salt, iterations, jvmCodec)
        assertTrue(PassphraseCrypto.verifyKeyCheckSentinel(sentinel.ciphertextBase64, sentinel.ivBase64, correctKey, jvmCodec))
        assertFalse(PassphraseCrypto.verifyKeyCheckSentinel(sentinel.ciphertextBase64, sentinel.ivBase64, wrongKey, jvmCodec))

        val envelope = PassphraseCrypto.encryptWithPassphraseKey("sensitive-payload", correctKey, salt, iterations, jvmCodec)
        PassphraseCrypto.decryptWithPassphraseKey(envelope.ciphertextBase64, envelope.ivBase64, wrongKey, jvmCodec)
    }

    @Test(expected = GeneralSecurityException::class)
    fun `tampered ciphertext fails AES-GCM authentication tag loudly`() {
        val salt = PassphraseCrypto.generateSaltBase64(jvmCodec)
        val iterations = PassphraseCrypto.DEFAULT_PBKDF2_ITERATIONS
        val key = PassphraseCrypto.derivePassphraseKey("amber-lavender-vault", salt, iterations, jvmCodec)
        val envelope = PassphraseCrypto.encryptWithPassphraseKey("{\"flow\":\"HEAVY\"}", key, salt, iterations, jvmCodec)

        val rawCipher = jvmCodec.decode(envelope.ciphertextBase64)
        rawCipher[0] = (rawCipher[0].toInt() xor 0xFF).toByte()
        val tamperedB64 = jvmCodec.encode(rawCipher)

        PassphraseCrypto.decryptWithPassphraseKey(tamperedB64, envelope.ivBase64, key, jvmCodec)
    }

    @Test
    fun `encrypting identical plaintext produces unique 12-byte IVs and opaque HMAC doc IDs hide record keys`() {
        val salt = PassphraseCrypto.generateSaltBase64(jvmCodec)
        val iterations = PassphraseCrypto.DEFAULT_PBKDF2_ITERATIONS
        val key = PassphraseCrypto.derivePassphraseKey("steady-pinecone-key", salt, iterations, jvmCodec)
        val otherKey = PassphraseCrypto.derivePassphraseKey("different-pinecone-key", salt, iterations, jvmCodec)

        val seenIvs = mutableSetOf<String>()
        val seenCiphertexts = mutableSetOf<String>()
        repeat(50) {
            val env = PassphraseCrypto.encryptWithPassphraseKey("identical-record", key, salt, iterations, jvmCodec)
            assertEquals(12, jvmCodec.decode(env.ivBase64).size)
            seenIvs.add(env.ivBase64)
            seenCiphertexts.add(env.ciphertextBase64)
        }
        assertEquals(50, seenIvs.size)
        assertEquals(50, seenCiphertexts.size)

        val opaqueId1 = PassphraseCrypto.hmacOpaqueId(key, "HEALTH_LOG:2026-12-04")
        val opaqueId1Repeat = PassphraseCrypto.hmacOpaqueId(key, "HEALTH_LOG:2026-12-04")
        val opaqueId2 = PassphraseCrypto.hmacOpaqueId(key, "HEALTH_LOG:2026-12-05")
        val opaqueOtherKey = PassphraseCrypto.hmacOpaqueId(otherKey, "HEALTH_LOG:2026-12-04")

        assertEquals(opaqueId1, opaqueId1Repeat)
        assertNotEquals(opaqueId1, opaqueId2)
        assertNotEquals(opaqueId1, opaqueOtherKey)
        assertFalse(opaqueId1.contains("2026-12-04"))
        assertTrue(opaqueId1.startsWith("rec_"))
    }

    @Test
    fun `benchmark restoring 1000 records with single 600000-iteration header master key and unique IVs`() {
        val passphrase = "wildflower-botanical-recovery-key"
        val (masterKey, header) = PassphraseCrypto.createBackupHeader(
            passphrase = passphrase,
            iterations = PassphraseCrypto.DEFAULT_PBKDF2_ITERATIONS,
            codec = jvmCodec
        )
        assertEquals(600_000, header.kdfIterations)

        val expectedPlaintexts = (0 until 1000).map { i ->
            """{"dateKey":"2026-01-${(i % 28 + 1).toString().padStart(2, '0')}","idx":$i,"flowLevel":"MEDIUM","waterMl":1750}"""
        }
        val encryptedRecords = expectedPlaintexts.mapIndexed { idx, jsonPayload ->
            val env = PassphraseCrypto.encryptRecordWithMasterKey(jsonPayload, masterKey, jvmCodec)
            EncryptedBackupRecord(
                recordId = "rec_$idx",
                ciphertextBase64 = env.ciphertextBase64,
                ivBase64 = env.ivBase64,
                legacySaltBase64 = null,
                legacyKdfIterations = null
            )
        }
        assertEquals(1000, encryptedRecords.map { it.ivBase64 }.toSet().size)

        val startNs = System.nanoTime()
        val restored = PassphraseCrypto.restoreBackupRecords(passphrase, header, encryptedRecords, jvmCodec)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        println("BENCHMARK: Restored ${restored.size} encrypted records (1 master key @ ${header.kdfIterations} PBKDF2 iters) in ${elapsedMs}ms")

        assertEquals(1000, restored.size)
        restored.forEachIndexed { idx, (id, plaintext) ->
            assertEquals("rec_$idx", id)
            assertEquals(expectedPlaintexts[idx], plaintext)
        }
        assertTrue("Expected 1000-record single-key restore to complete under 5000ms, took ${elapsedMs}ms", elapsedMs < 5_000L)
    }

    @Test
    fun `restoreBackupRecords transparently decrypts legacy per-doc-salt records alongside header-key records`() {
        val passphrase = "mixed-legacy-and-v2-passphrase"
        val (masterKey, header) = PassphraseCrypto.createBackupHeader(passphrase, 600_000, jvmCodec)

        val legacySalt = PassphraseCrypto.generateSaltBase64(jvmCodec)
        val legacyKey = PassphraseCrypto.derivePassphraseKey(passphrase, legacySalt, 100_000, jvmCodec)
        val legacyEnv = PassphraseCrypto.encryptWithPassphraseKey("""{"legacy":true}""", legacyKey, legacySalt, 100_000, jvmCodec)

        val newEnv = PassphraseCrypto.encryptRecordWithMasterKey("""{"v2":true}""", masterKey, jvmCodec)

        val restored = PassphraseCrypto.restoreBackupRecords(
            passphrase = passphrase,
            header = header,
            records = listOf(
                EncryptedBackupRecord("legacy_1", legacyEnv.ciphertextBase64, legacyEnv.ivBase64, legacyEnv.saltBase64, legacyEnv.kdfIterations),
                EncryptedBackupRecord("v2_1", newEnv.ciphertextBase64, newEnv.ivBase64, null, null)
            ),
            codec = jvmCodec
        )
        assertEquals(listOf("legacy_1" to """{"legacy":true}""", "v2_1" to """{"v2":true}"""), restored)
    }

    @Test
    fun `rejects new backup header creation below 600000 KDF iterations`() {
        listOf(0, 10_000, 100_000, 310_000, 599_999).forEach { lowIterations ->
            val failed = runCatching {
                PassphraseCrypto.createBackupHeader("strong-botanical-pass", lowIterations, jvmCodec)
            }.exceptionOrNull()
            assertTrue(
                "Expected IllegalArgumentException for new header iterations=$lowIterations, got $failed",
                failed is IllegalArgumentException
            )
        }
    }

    @Test
    fun `accepts legacy 100000 and 310000 headers for read and re-encrypts under a fresh 600k header`() {
        val passphrase = "legacy-upgrade-passphrase"
        listOf(100_000, 310_000).forEach { legacyIter ->
            val legacySalt = PassphraseCrypto.generateSaltBase64(jvmCodec)
            val legacyKey = PassphraseCrypto.derivePassphraseKey(passphrase, legacySalt, legacyIter, jvmCodec)
            val legacyCheck = PassphraseCrypto.createKeyCheckSentinel(legacyKey, legacySalt, legacyIter, jvmCodec)
            val legacyHeader = BackupHeader(legacySalt, legacyIter, legacyCheck.ciphertextBase64, legacyCheck.ivBase64)
            val legacyEnv = PassphraseCrypto.encryptWithPassphraseKey("""{"day":"2026-01-01"}""", legacyKey, "", legacyIter, jvmCodec)
            val legacyRec = EncryptedBackupRecord("HEALTH_LOG:2026-01-01", legacyEnv.ciphertextBase64, legacyEnv.ivBase64)

            val policyResult = PassphraseCrypto.restoreBackupWithPolicy(passphrase, legacyHeader, listOf(legacyRec), jvmCodec)
            assertTrue("Expected legacy $legacyIter header to flag re-encryption", policyResult.needsReencryptionTo600k)
            assertEquals(legacyIter, policyResult.detectedIterations)
            assertEquals(listOf("HEALTH_LOG:2026-01-01" to """{"day":"2026-01-01"}"""), policyResult.records)

            // Re-encrypt under a fresh 600,000-iteration header
            val (freshHeader, upgradedRecords) = PassphraseCrypto.upgradeRecordsToFresh600kHeader(
                passphrase = passphrase,
                domainRecords = policyResult.records,
                codec = jvmCodec
            )
            assertEquals(600_000, freshHeader.kdfIterations)
            assertNotEquals(legacySalt, freshHeader.kdfSaltBase64)
            assertEquals(1, upgradedRecords.size)
            assertNotEquals(legacyRec.ivBase64, upgradedRecords.first().ivBase64)

            val postUpgrade = PassphraseCrypto.restoreBackupWithPolicy(passphrase, freshHeader, upgradedRecords, jvmCodec)
            assertFalse(postUpgrade.needsReencryptionTo600k)
            assertEquals(600_000, postUpgrade.detectedIterations)
            assertEquals("""{"day":"2026-01-01"}""", postUpgrade.records.single().second)
        }
    }

    @Test
    fun `warns and rejects any unexpected or downgraded KDF iteration count on read as possible tampering`() {
        val passphrase = "tampered-header-passphrase"
        listOf(-1, 0, 1, 50_000, 200_000, 309_999, 599_999, 1_500_000).forEach { suspectIter ->
            val salt = PassphraseCrypto.generateSaltBase64(jvmCodec)
            val effectiveIter = if (suspectIter > 0) suspectIter else 1
            val derived = PassphraseCrypto.derivePassphraseKey(passphrase, salt, effectiveIter, jvmCodec)
            val sentinel = PassphraseCrypto.createKeyCheckSentinel(derived, salt, effectiveIter, jvmCodec)
            val tamperedHeader = BackupHeader(salt, suspectIter, sentinel.ciphertextBase64, sentinel.ivBase64)

            val err = runCatching {
                PassphraseCrypto.restoreBackupWithPolicy(passphrase, tamperedHeader, emptyList(), jvmCodec)
            }.exceptionOrNull()
            assertTrue(
                "Expected KdfTamperingException for suspect header iterations=$suspectIter, got $err",
                err is PassphraseCrypto.KdfTamperingException
            )
            assertTrue(err!!.message!!.contains("tamper", ignoreCase = true))
        }
    }
}
