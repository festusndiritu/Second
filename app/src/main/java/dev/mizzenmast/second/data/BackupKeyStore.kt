package dev.mizzenmast.second.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Remembers the backup key so the user types the backup password once, not on
 * every backup.
 *
 * What is stored is the PBKDF2-derived key (never the password itself),
 * encrypted by a non-exportable Android Keystore key. That is the same level
 * of protection the account list already has (see AccountStorage): anyone who
 * could read this could already read the accounts. The password is only
 * needed again when restoring onto a device that doesn't have this key, or
 * from a backup made with a different password.
 *
 * Clearing app data or moving to a new phone drops the stored key, which is
 * the point: the password is what carries a backup between devices.
 */
class BackupKeyStore(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences("second_backup_key", Context.MODE_PRIVATE)

    val isConfigured: Boolean
        get() = prefs.contains(KEY_SALT) && prefs.contains(KEY_WRAPPED)

    /** The stored key, or null if none is set (or the Keystore entry is gone). */
    fun load(): BackupCrypto.BackupKey? {
        val salt = prefs.getString(KEY_SALT, null) ?: return null
        val wrapped = prefs.getString(KEY_WRAPPED, null) ?: return null
        return runCatching {
            val combined = Base64.decode(wrapped, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                wrapKey(),
                GCMParameterSpec(GCM_TAG_LENGTH, combined.copyOfRange(0, GCM_IV_LENGTH))
            )
            val raw = cipher.doFinal(combined.copyOfRange(GCM_IV_LENGTH, combined.size))
            BackupCrypto.BackupKey(
                salt = Base64.decode(salt, Base64.NO_WRAP),
                key = SecretKeySpec(raw, "AES")
            )
        }.getOrNull()
    }

    /** Derives and stores a key for a new password. Replaces any previous one. */
    fun setPassword(password: CharArray) = store(BackupCrypto.newKey(password))

    /** Stores a key derived elsewhere, e.g. after a restore proved the password right. */
    fun store(backupKey: BackupCrypto.BackupKey) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrapKey())
        val wrapped = cipher.iv + cipher.doFinal(backupKey.key.encoded)

        prefs.edit {
            putString(KEY_SALT, Base64.encodeToString(backupKey.salt, Base64.NO_WRAP))
            putString(KEY_WRAPPED, Base64.encodeToString(wrapped, Base64.NO_WRAP))
        }
    }

    fun clear() {
        prefs.edit { this.clear() }
    }

    private fun wrapKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
        }.generateKey()
    }

    private companion object {
        const val KEY_SALT = "salt"
        const val KEY_WRAPPED = "wrapped_key"
        const val KEY_ALIAS = "second_backup_wrap_key"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_LENGTH = 12
        const val GCM_TAG_LENGTH = 128
    }
}
