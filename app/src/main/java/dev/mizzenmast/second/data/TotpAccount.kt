package dev.mizzenmast.second.data

import java.util.UUID

data class TotpAccount(
    val id: String = UUID.randomUUID().toString(),
    val issuer: String,
    val accountName: String,
    val secret: String,
    val algorithm: String = "SHA1",
    val digits: Int = 6,
    val period: Long = 30L
)