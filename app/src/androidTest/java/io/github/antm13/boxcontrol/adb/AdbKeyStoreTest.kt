package io.github.antm13.boxcontrol.adb

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AdbKeyStoreTest {
    @Test
    fun keyCanSignAdbTokenAndExposePublicRecord() {
        val keys = AdbKeyStore()
        val signature = keys.signAdbToken(ByteArray(20) { it.toByte() })
        val publicRecord = keys.adbPublicKey()

        assertEquals(256, signature.size)
        assertTrue(publicRecord.size > 524)
        assertEquals(0, publicRecord.last().toInt())
        assertTrue(keys.fingerprint().contains(':'))
    }

    @Test
    fun certificateInitializesKeyWhenRequestedFirst() {
        val keys = AdbKeyStore()

        val certificate = keys.certificate()

        assertEquals("RSA", certificate.publicKey.algorithm)
        assertTrue(keys.exists())
    }

    @Test
    fun deletingKeyChangesFingerprintOnNextAccess() {
        val keys = AdbKeyStore()
        val originalFingerprint = keys.fingerprint()

        keys.delete()
        val replacementFingerprint = keys.fingerprint()

        assertNotEquals(originalFingerprint, replacementFingerprint)
    }
}
