package io.github.antm13.boxcontrol.adb

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.PrivateKey
import java.security.cert.Certificate
import java.util.Date
import javax.security.auth.x500.X500Principal

class AdbKeyStore {
    private val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    fun getOrCreate(): KeyPair {
        val existing = store.getEntry(ALIAS, null) as? KeyStore.PrivateKeyEntry
        if (existing != null) return KeyPair(existing.certificate.publicKey, existing.privateKey)

        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, KEYSTORE)
        generator.initialize(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setKeySize(2048)
                .setDigests(
                    KeyProperties.DIGEST_NONE,
                    KeyProperties.DIGEST_SHA1,
                    KeyProperties.DIGEST_SHA256,
                    KeyProperties.DIGEST_SHA512,
                )
                .setSignaturePaddings(
                    KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,
                    KeyProperties.SIGNATURE_PADDING_RSA_PSS,
                )
                .setUserAuthenticationRequired(false)
                .setCertificateSubject(X500Principal("CN=Box Control ADB"))
                .setCertificateSerialNumber(BigInteger.valueOf(System.currentTimeMillis()))
                .setCertificateNotBefore(Date(System.currentTimeMillis() - 86_400_000L))
                .setCertificateNotAfter(Date(System.currentTimeMillis() + 788_400_000_000L))
                .build()
        )
        return generator.generateKeyPair()
    }

    fun signAdbToken(token: ByteArray): ByteArray {
        require(token.size == 20) { "ADB token must contain 20 bytes" }
        val signature = Signature.getInstance("NONEwithRSA")
        signature.initSign(getOrCreate().private)
        signature.update(SHA1_DIGEST_INFO)
        signature.update(token)
        return signature.sign()
    }

    fun adbPublicKey(): ByteArray {
        val publicKey = getOrCreate().public as RSAPublicKey
        val modulus = publicKey.modulus
        val wordBase = BigInteger.ONE.shiftLeft(32)
        val lowWord = modulus.and(wordBase.subtract(BigInteger.ONE))
        val n0inv = wordBase.subtract(lowWord.modInverse(wordBase)).and(wordBase.subtract(BigInteger.ONE))
        val rr = BigInteger.ONE.shiftLeft(4096).mod(modulus)

        val struct = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(64)
            .putInt(n0inv.toLong().toInt())
            .put(littleEndian(modulus, 256))
            .put(littleEndian(rr, 256))
            .putInt(publicKey.publicExponent.toInt())
            .array()
        val encoded = Base64.encodeToString(struct, Base64.NO_WRAP)
        return "$encoded boxcontrol@android\u0000".toByteArray(Charsets.UTF_8)
    }

    fun fingerprint(): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(getOrCreate().public.encoded)
        return bytes.joinToString(":") { "%02X".format(it) }
    }

    fun delete() = store.deleteEntry(ALIAS)
    fun exists(): Boolean = store.containsAlias(ALIAS)
    fun privateKey(): PrivateKey = getOrCreate().private
    fun certificate(): Certificate {
        getOrCreate()
        return (store.getEntry(ALIAS, null) as KeyStore.PrivateKeyEntry).certificate
    }

    private fun littleEndian(value: BigInteger, size: Int): ByteArray {
        val bigEndian = value.toByteArray().let { if (it.size > size) it.copyOfRange(it.size - size, it.size) else it }
        return ByteArray(size).also { target ->
            for (index in bigEndian.indices) target[index] = bigEndian[bigEndian.lastIndex - index]
        }
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "box_control_adb_rsa_v1"
        val SHA1_DIGEST_INFO = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02,
            0x1a, 0x05, 0x00, 0x04, 0x14,
        )
    }
}
