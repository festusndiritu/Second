package dev.mizzenmast.second.data

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The portable format: everything leaving the device is encrypted here first,
 * with a password only the user has. Drive holds the ciphertext and nothing
 * else — losing the password means losing the backup, which is the trade we
 * want for 2FA seeds.
 *
 * Layout: base64(salt).base64(iv).base64(ciphertext)
 * KDF: PBKDF2WithHmacSHA256, 210k iterations, 256-bit key
 * Cipher: AES/GCM/NoPadding — authenticated, so a wrong password fails loudly
 * instead of quietly producing garbage.
 *
 * Uses org.json, which ships with Android, rather than pulling in a
 * serialization library.
 */
object BackupCrypto {

    private const val ITERATIONS = 210_000
    private const val KEY_LENGTH_BITS = 256
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val SALT_LENGTH_BYTES = 16
    private const val IV_LENGTH_BYTES = 12

    class WrongPasswordException : Exception("Incorrect password, or the file is damaged.")

    fun accountsToJson(accounts: List<TotpAccount>): String {
        val array = JSONArray()
        for (account in accounts) {
            array.put(
                JSONObject().apply {
                    put("id", account.id)
                    put("issuer", account.issuer)
                    put("accountName", account.accountName)
                    put("secret", account.secret)
                    put("algorithm", account.algorithm)
                    put("digits", account.digits)
                    put("period", account.period)
                }
            )
        }
        return JSONObject().apply {
            put("app", "Second")
            put("version", 1)
            put("accounts", array)
        }.toString()
    }

    fun jsonToAccounts(json: String): List<TotpAccount> {
        val array = JSONObject(json).getJSONArray("accounts")
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                add(
                    TotpAccount(
                        id = obj.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                        issuer = obj.optString("issuer", "Unknown"),
                        accountName = obj.optString("accountName", ""),
                        secret = obj.getString("secret"),
                        algorithm = obj.optString("algorithm", "SHA1"),
                        digits = obj.optInt("digits", 6),
                        period = obj.optLong("period", 30L)
                    )
                )
            }
        }
    }

    /**
     * Restores are additive. Anything already on this device wins, so a stale
     * backup can't silently undo a rename or clobber a newer account.
     * Returns the merged list plus how many were actually new.
     */
    fun merge(existing: List<TotpAccount>, incoming: List<TotpAccount>): Pair<List<TotpAccount>, Int> {
        val known = existing.map { it.secret.uppercase() }.toMutableSet()
        val added = incoming.filter { known.add(it.secret.uppercase()) }
        return (existing + added) to added.size
    }

    /**
     * A derived key plus the salt it came from. Deriving costs 210k PBKDF2
     * rounds, so it happens once when the user sets a backup password; after
     * that the key is kept (wrapped by the Keystore, see BackupKeyStore) and
     * every later backup just encrypts with it. The salt travels inside each
     * backup, so any device that knows the password can still re-derive the
     * same key and restore.
     */
    class BackupKey(val salt: ByteArray, val key: SecretKeySpec)

    fun newKey(password: CharArray): BackupKey {
        val salt = ByteArray(SALT_LENGTH_BYTES).also(SecureRandom()::nextBytes)
        return BackupKey(salt, deriveKey(password, salt))
    }

    fun keyFromPassword(password: CharArray, salt: ByteArray): BackupKey =
        BackupKey(salt, deriveKey(password, salt))

    /** The salt stored in a payload, or null if it isn't one of ours. */
    fun saltOf(payload: String): ByteArray? = runCatching {
        val parts = payload.trim().split(".")
        if (parts.size != 3) null else Base64.decode(parts[0], Base64.NO_WRAP)
    }.getOrNull()

    /** Fresh random IV every time; the key and salt are reused. */
    fun encrypt(plainText: String, backupKey: BackupKey): String {
        val iv = ByteArray(IV_LENGTH_BYTES).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, backupKey.key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val cipherText = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))

        return listOf(backupKey.salt, iv, cipherText)
            .joinToString(".") { Base64.encodeToString(it, Base64.NO_WRAP) }
    }

    /** Restore with an already-derived key (same device, same password). */
    fun decrypt(payload: String, backupKey: BackupKey): String =
        decryptWith(payload) { backupKey.key }

    /** Restore with a typed password (new device, or a different password). */
    fun decrypt(payload: String, password: CharArray): String =
        decryptWith(payload) { salt -> deriveKey(password, salt) }

    private fun decryptWith(payload: String, keyFor: (ByteArray) -> SecretKeySpec): String {
        val parts = payload.trim().split(".")
        if (parts.size != 3) throw WrongPasswordException()

        return try {
            val salt = Base64.decode(parts[0], Base64.NO_WRAP)
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipherText = Base64.decode(parts[2], Base64.NO_WRAP)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                keyFor(salt),
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            )
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        } catch (_: Exception) {
            throw WrongPasswordException()
        }
    }

    fun deriveKey(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }
}
