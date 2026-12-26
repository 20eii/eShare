package com.eshare.app

import org.json.JSONObject

/**
 * Version 2 Wi-Fi Direct invitation. The QR deliberately contains no IP address:
 * the Group Owner address is obtained from WifiP2pManager after association.
 */
internal object EShareP2pInvitePayload {
    data class Invite(
        val ssid: String,
        val passphrase: String,
        val port: Int
    )

    fun build(ssid: String, passphrase: String, port: Int): String {
        require(isValidSsid(ssid)) { "SSID Wi-Fi Direct tidak valid" }
        require(isValidPassphrase(passphrase)) { "Passphrase Wi-Fi Direct tidak valid" }
        require(port in 1..65535) { "Port tidak valid" }
        return JSONObject()
            .put("v", 2)
            .put("mode", "p2p")
            .put("ssid", ssid)
            .put("passphrase", passphrase)
            .put("port", port)
            .toString()
    }

    fun parse(raw: String): Invite? = runCatching {
        val json = JSONObject(raw)
        if (json.optInt("v", -1) != 2 || json.optString("mode") != "p2p") return null
        val ssid = json.optString("ssid")
        val passphrase = json.optString("passphrase")
        val port = json.optInt("port", -1)
        if (!isValidSsid(ssid) || !isValidPassphrase(passphrase) || port !in 1..65535) return null
        Invite(ssid, passphrase, port)
    }.getOrNull()

    internal fun isValidSsid(ssid: String): Boolean =
        ssid.startsWith("DIRECT-") && ssid.toByteArray(Charsets.UTF_8).size <= 32

    internal fun isValidPassphrase(passphrase: String): Boolean =
        passphrase.length in 8..63
}
