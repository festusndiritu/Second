package dev.mizzenmast.second.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.accountDataStore by preferencesDataStore(name = "second_accounts")

/**
 * Accounts are stored as one AES/GCM blob whose key lives in the Android
 * Keystore, so it never leaves the device. That's also why allowBackup is off
 * in the manifest: Google's auto-backup would copy ciphertext that the new
 * device has no key for. Moving between devices goes through BackupCrypto,
 * which is keyed by a password the user knows.
 */
class AccountStorage(context: Context) {

    private val appContext = context.applicationContext

    suspend fun getAccounts(): List<TotpAccount> {
        val encrypted = appContext.accountDataStore.data.first()[ACCOUNTS_KEY] ?: return emptyList()
        return runCatching { BackupCrypto.jsonToAccounts(decrypt(encrypted)) }.getOrDefault(emptyList())
    }

    suspend fun addAccount(account: TotpAccount) = save(getAccounts() + account)

    /** Puts an account back at its old position (used by Undo). */
    suspend fun insertAt(index: Int, account: TotpAccount) {
        val list = getAccounts().toMutableList()
        list.add(index.coerceIn(0, list.size), account)
        save(list)
    }

    suspend fun updateAccount(account: TotpAccount) =
        save(getAccounts().map { if (it.id == account.id) account else it })

    suspend fun deleteAccount(id: String) = save(getAccounts().filterNot { it.id == id })

    /** Used by restore/import. Caller has already merged. */
    suspend fun replaceAll(accounts: List<TotpAccount>) = save(accounts)

    /** Moves an account one slot up or down; no-op at the ends. */
    suspend fun move(id: String, up: Boolean) {
        val list = getAccounts().toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = if (up) from - 1 else from + 1
        if (from < 0 || to !in list.indices) return
        list.add(to, list.removeAt(from))
        save(list)
    }

    private suspend fun save(accounts: List<TotpAccount>) {
        val payload = encrypt(BackupCrypto.accountsToJson(accounts))
        appContext.accountDataStore.edit { it[ACCOUNTS_KEY] = payload }
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val body = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(cipher.iv + body, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > GCM_IV_LENGTH)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            key(),
            GCMParameterSpec(GCM_TAG_LENGTH, combined.copyOfRange(0, GCM_IV_LENGTH))
        )
        return String(
            cipher.doFinal(combined.copyOfRange(GCM_IV_LENGTH, combined.size)),
            StandardCharsets.UTF_8
        )
    }

    private fun key(): SecretKey {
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
        val ACCOUNTS_KEY = stringPreferencesKey("encrypted_accounts")
        const val KEY_ALIAS = "second_totp_key"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_LENGTH = 12
        const val GCM_TAG_LENGTH = 128
    }
}
