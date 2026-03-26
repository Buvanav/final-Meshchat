package com.meshchat.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.*
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-End Encryption for MeshChat.
 *
 * Scheme: ECDH key exchange + AES-256-GCM hybrid encryption.
 *
 *  ENCRYPT (sender A → recipient C):
 *   1. A generates an ephemeral EC key-pair.
 *   2. A performs ECDH with C's public key → shared secret.
 *   3. Derive AES-256 key from shared secret via SHA-256.
 *   4. Encrypt plaintext with AES-GCM → (ciphertext, iv).
 *   5. Send: senderPublicKey=ephemeralPub, encryptedBody=ciphertext, iv=iv.
 *
 *  DECRYPT (recipient C):
 *   1. C performs ECDH between C's private key and sender's ephemeral public key.
 *   2. Derive AES-256 key via SHA-256.
 *   3. Decrypt ciphertext with AES-GCM.
 *
 * The relay node B only ever sees the encrypted blob and can't derive the secret
 * because it has neither C's private key nor the ephemeral private key.
 */
object E2EEncryption {

    private const val TAG = "E2EEncryption"
    private const val KEY_ALIAS = "MeshChatIdentityKey"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val EC_CURVE = "secp256r1"
    private const val AES_MODE = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH = 128

    // ─── Identity key management ────────────────────────────────────────────

    /** Get or create this device's EC identity key pair in the Android Keystore. */
    fun getOrCreateIdentityKeyPair(): KeyPair {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

        return if (keyStore.containsAlias(KEY_ALIAS)) {
            val privateKey = keyStore.getKey(KEY_ALIAS, null) as PrivateKey
            val publicKey = keyStore.getCertificate(KEY_ALIAS).publicKey
            KeyPair(publicKey, privateKey)
        } else {
            val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE)
            kpg.initialize(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_AGREE_KEY
                )
                    .setAlgorithmParameterSpec(ECGenParameterSpec(EC_CURVE))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build()
            )
            kpg.generateKeyPair()
        }
    }

    /** Export our public key as a Base64 string to share with peers. */
    fun exportPublicKey(keyPair: KeyPair): String {
        return Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
    }

    /** Import a peer's public key from a Base64 string. */
    fun importPublicKey(base64: String): PublicKey {
        val bytes = Base64.decode(base64, Base64.NO_WRAP)
        val spec = X509EncodedKeySpec(bytes)
        return KeyFactory.getInstance("EC").generatePublic(spec)
    }

    // ─── Encryption ─────────────────────────────────────────────────────────

    /**
     * Encrypt [plaintext] for [recipientPublicKeyB64].
     * Returns Triple(encryptedBody, ephemeralPublicKeyB64, ivB64).
     */
    fun encrypt(plaintext: String, recipientPublicKeyB64: String): Triple<String, String, String> {
        val recipientPublicKey = importPublicKey(recipientPublicKeyB64)

        // 1. Generate ephemeral EC key pair (software, not Keystore — we only need it once)
        val ephemeralKpg = KeyPairGenerator.getInstance("EC")
        ephemeralKpg.initialize(ECGenParameterSpec(EC_CURVE))
        val ephemeralKp = ephemeralKpg.generateKeyPair()

        // 2. ECDH shared secret
        val aesKey = deriveAesKey(ephemeralKp.private, recipientPublicKey)

        // 3. AES-GCM encrypt
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(AES_MODE)
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_LENGTH, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

        return Triple(
            Base64.encodeToString(ciphertext, Base64.NO_WRAP),
            Base64.encodeToString(ephemeralKp.public.encoded, Base64.NO_WRAP),
            Base64.encodeToString(iv, Base64.NO_WRAP)
        )
    }

    // ─── Decryption ─────────────────────────────────────────────────────────

    /**
     * Decrypt a message addressed to us.
     * [encryptedBodyB64]       – Base64 AES-GCM ciphertext
     * [ephemeralPublicKeyB64]  – sender's ephemeral EC public key (stored in senderPublicKey field)
     * [ivB64]                  – Base64 IV
     * [ourPrivateKey]          – our Keystore private key
     */
    fun decrypt(
        encryptedBodyB64: String,
        ephemeralPublicKeyB64: String,
        ivB64: String,
        ourPrivateKey: PrivateKey
    ): String {
        val ephemeralPublicKey = importPublicKey(ephemeralPublicKeyB64)
        val aesKey = deriveAesKey(ourPrivateKey, ephemeralPublicKey)

        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        val ciphertext = Base64.decode(encryptedBodyB64, Base64.NO_WRAP)

        val cipher = Cipher.getInstance(AES_MODE)
        cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_LENGTH, iv))
        val plainBytes = cipher.doFinal(ciphertext)
        return String(plainBytes, Charsets.UTF_8)
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private fun deriveAesKey(privateKey: PrivateKey, publicKey: PublicKey): SecretKey {
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(privateKey)
        ka.doPhase(publicKey, true)
        val sharedSecret = ka.generateSecret()

        // Derive a 256-bit AES key via SHA-256
        val digest = MessageDigest.getInstance("SHA-256")
        val keyBytes = digest.digest(sharedSecret)
        return SecretKeySpec(keyBytes, "AES")
    }
}
