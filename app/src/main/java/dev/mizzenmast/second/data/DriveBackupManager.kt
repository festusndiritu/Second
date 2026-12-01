package dev.mizzenmast.second.data

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Keeps exactly one file in the user's hidden Drive "app data" folder. It
 * doesn't appear in their normal Drive, no other app can reach it, and the
 * contents were already encrypted by BackupCrypto before this class ever sees
 * them — so Drive is storing an opaque blob, not 2FA seeds.
 *
 * Auth goes through Identity/AuthorizationClient (the current API — the old
 * GoogleSignIn path is deprecated), and the Drive calls are plain REST over
 * HttpURLConnection so there's no google-api-client dependency to carry.
 */
class DriveBackupManager(context: Context) {

    private val appContext = context.applicationContext
    private val driveScope = Scope("https://www.googleapis.com/auth/drive.appdata")

    /** Thrown when Google needs the user to tap "Allow" before we can continue. */
    class ConsentRequired(val intentSender: IntentSender) : Exception("Drive access not granted yet")

    /**
     * Returns a short-lived access token, or throws [ConsentRequired] the first
     * time round so the caller can show the consent sheet.
     */
    suspend fun accessToken(): String {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(driveScope))
            .build()

        val result = Identity.getAuthorizationClient(appContext).authorize(request).await()

        result.pendingIntent?.takeIf { result.hasResolution() }?.let {
            throw ConsentRequired(it.intentSender)
        }

        return result.accessToken ?: error("Google didn't return an access token.")
    }

    /** Call this with the data from the consent screen's result. */
    fun tokenFromConsentResult(data: Intent?): String? =
        runCatching {
            Identity.getAuthorizationClient(appContext)
                .getAuthorizationResultFromIntent(data)
                .accessToken
        }.getOrNull()

    /** Uploads the encrypted payload, replacing any previous backup. */
    suspend fun upload(token: String, encryptedPayload: String) = withContext(Dispatchers.IO) {
        val existingId = findBackupFileId(token)

        val metadata = JSONObject().apply {
            put("name", BACKUP_FILE_NAME)
            if (existingId == null) put("parents", org.json.JSONArray().put("appDataFolder"))
        }

        val boundary = "second-" + System.nanoTime()
        val body = buildString {
            append("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadata.toString())
            append("\r\n--$boundary\r\nContent-Type: text/plain\r\n\r\n")
            append(encryptedPayload)
            append("\r\n--$boundary--\r\n")
        }

        val url = if (existingId == null) {
            "$UPLOAD_BASE?uploadType=multipart"
        } else {
            "$UPLOAD_BASE/$existingId?uploadType=multipart"
        }

        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            // HttpURLConnection on Android throws ProtocolException for PATCH,
            // which made every backup after the first one fail. Google's APIs
            // accept a POST with this override header instead.
            requestMethod = "POST"
            if (existingId != null) setRequestProperty("X-HTTP-Method-Override", "PATCH")
            doOutput = true
            connectTimeout = TIMEOUT
            readTimeout = TIMEOUT
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        }

        try {
            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { it.write(body) }
            val code = connection.responseCode
            if (code !in 200..299) error("Drive rejected the upload (HTTP $code)")
        } finally {
            connection.disconnect()
        }
    }

    /** Returns the encrypted payload, or null if nothing has been backed up yet. */
    suspend fun download(token: String): String? = withContext(Dispatchers.IO) {
        val fileId = findBackupFileId(token) ?: return@withContext null
        val connection = (URL("$API_BASE/$fileId?alt=media").openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT
            readTimeout = TIMEOUT
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun findBackupFileId(token: String): String? {
        val query = URLEncoder.encode("name = '$BACKUP_FILE_NAME'", "UTF-8")
        val connection = (
            URL("$API_BASE?spaces=appDataFolder&q=$query&fields=files(id)")
                .openConnection() as HttpURLConnection
            ).apply {
            connectTimeout = TIMEOUT
            readTimeout = TIMEOUT
            setRequestProperty("Authorization", "Bearer $token")
        }

        val text = try {
            val code = connection.responseCode
            if (code !in 200..299) error("Drive lookup failed (HTTP $code)")
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }

        val files = JSONObject(text).optJSONArray("files") ?: return null
        return if (files.length() > 0) files.getJSONObject(0).getString("id") else null
    }

    private suspend fun com.google.android.gms.tasks.Task<AuthorizationResult>.await(): AuthorizationResult =
        suspendCancellableCoroutine { continuation ->
            addOnSuccessListener { continuation.resume(it) }
            addOnFailureListener { continuation.resumeWithException(it) }
        }

    private companion object {
        const val BACKUP_FILE_NAME = "second_backup.enc"
        const val API_BASE = "https://www.googleapis.com/drive/v3/files"
        const val UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3/files"
        const val TIMEOUT = 20_000
    }
}
