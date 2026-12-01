package dev.mizzenmast.second.totp

import dev.mizzenmast.second.data.TotpAccount
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object TotpGenerator {

    private const val BASE32_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun generate(
        account: TotpAccount,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        val key = decodeBase32(account.secret)

        val counter =
            timestampMillis / 1000L / account.period

        val counterBytes = ByteBuffer
            .allocate(8)
            .order(ByteOrder.BIG_ENDIAN)
            .putLong(counter)
            .array()

        val macAlgorithm =
            when (account.algorithm.uppercase()) {
                "SHA256" -> "HmacSHA256"
                "SHA512" -> "HmacSHA512"
                else -> "HmacSHA1"
            }

        val mac = Mac.getInstance(macAlgorithm)

        mac.init(
            SecretKeySpec(
                key,
                macAlgorithm
            )
        )

        val hash = mac.doFinal(counterBytes)

        val offset =
            hash[hash.lastIndex].toInt() and 0x0F

        val binary =
            ((hash[offset].toInt() and 0x7F) shl 24) or
                    ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                    ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                    (hash[offset + 3].toInt() and 0xFF)

        val modulus =
            when (account.digits) {
                8 -> 100_000_000
                else -> 1_000_000
            }

        return (binary % modulus)
            .toString()
            .padStart(account.digits, '0')
    }

    fun secondsRemaining(
        account: TotpAccount,
        timestampMillis: Long = System.currentTimeMillis()
    ): Int {
        val elapsed =
            timestampMillis / 1000L

        return (
                account.period -
                        (elapsed % account.period)
                ).toInt()
    }

    fun progress(
        account: TotpAccount,
        timestampMillis: Long = System.currentTimeMillis()
    ): Float {
        val elapsed =
            timestampMillis / 1000L

        val position =
            elapsed % account.period

        return 1f -
                position / account.period.toFloat()
    }

    fun isValidSecret(
        secret: String
    ): Boolean {
        return try {
            decodeBase32(secret)
            true
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun decodeBase32(
        input: String
    ): ByteArray {
        val clean = input
            .uppercase()
            .replace(" ", "")
            .replace("-", "")
            .trimEnd('=')

        require(clean.isNotEmpty()) {
            "Secret cannot be empty"
        }

        val output = ByteArray(
            clean.length * 5 / 8
        )

        var buffer = 0
        var bitsLeft = 0
        var outputIndex = 0

        for (character in clean) {
            val value =
                BASE32_ALPHABET.indexOf(character)

            require(value >= 0) {
                "Invalid Base32 secret"
            }

            buffer = (buffer shl 5) or value
            bitsLeft += 5

            if (bitsLeft >= 8) {
                bitsLeft -= 8

                output[outputIndex++] =
                    (buffer shr bitsLeft).toByte()
            }
        }

        return output.copyOf(outputIndex)
    }
}