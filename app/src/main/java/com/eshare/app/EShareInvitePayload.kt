package com.eshare.app

/**
 * Backward-compatible parser/builder for eShare QR invite payloads.
 * ESHARE1 and ESHARE2 remain accepted with their existing field positions.
 */
internal object EShareInvitePayload {
    data class Invite(
        val ssid: String,
        val password: String,
        val host: String,
        val securityType: Int
    )

    fun build(ssid: String, password: String, host: String, port: Int, securityType: Int): String =
        "ESHARE2|$ssid|$password|$host|$port|$securityType"

    fun parse(raw: String): Invite? {
        val parts = raw.split("|")
        if (parts.size < 5 || (parts[0] != "ESHARE1" && parts[0] != "ESHARE2")) return null
        val ssid = parts[1].trim()
        val password = parts[2]
        val host = parts[3].trim()
        val securityType = if (parts.size >= 6) parts[5].toIntOrNull() ?: -1 else -1
        if (ssid.isBlank() || host.isBlank() || (password.isBlank() && securityType != 0)) return null
        return Invite(ssid, password, host, securityType)
    }
}
