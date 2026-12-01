package dev.mizzenmast.second.data

import android.net.Uri
import androidx.core.net.toUri

object OtpAuthParser {
    fun parse(uriString: String): TotpAccount? {
        return try {
            val uri = uriString.toUri()

            if (
                uri.scheme?.lowercase() != "otpauth" ||
                uri.host?.lowercase() != "totp"
            ) {
                return null
            }

            val secret = uri
                .getQueryParameter("secret")
                ?.replace(" ", "")
                ?.replace("-", "")
                ?.uppercase()
                ?: return null

            if (!isValidBase32(secret)) {
                return null
            }

            val label = uri.path
                ?.removePrefix("/")
                ?.let(Uri::decode)
                ?.trim()
                ?: return null

            if (label.isBlank()) {
                return null
            }

            val labelParts = label.split(":", limit = 2)

            val labelIssuer =
                if (labelParts.size == 2) {
                    labelParts[0].trim()
                } else {
                    ""
                }

            val accountName =
                if (labelParts.size == 2) {
                    labelParts[1].trim()
                } else {
                    label.trim()
                }

            if (accountName.isBlank()) {
                return null
            }

            val issuer =
                uri.getQueryParameter("issuer")
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: labelIssuer

            val algorithm =
                uri.getQueryParameter("algorithm")
                    ?.uppercase()
                    ?: "SHA1"

            val digits =
                uri.getQueryParameter("digits")
                    ?.toIntOrNull()
                    ?: 6

            val period =
                uri.getQueryParameter("period")
                    ?.toLongOrNull()
                    ?: 30L

            if (
                algorithm !in setOf(
                    "SHA1",
                    "SHA256",
                    "SHA512"
                )
            ) {
                return null
            }

            if (digits !in setOf(6, 8)) {
                return null
            }

            if (period <= 0) {
                return null
            }

            TotpAccount(
                issuer = issuer.ifBlank { "Unknown" },
                accountName = accountName,
                secret = secret,
                algorithm = algorithm,
                digits = digits,
                period = period
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun isValidBase32(secret: String): Boolean {
        if (secret.isBlank()) {
            return false
        }

        val alphabet =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

        return secret.all {
            it in alphabet
        }
    }
}