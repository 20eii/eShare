package com.eshare.app

/**
 * Maps Android SoftAP security types to the client join mode.
 * Keep the WPA3 transition fallback compatible with existing invitations.
 */
internal object EShareWifiJoinPolicy {
    fun attemptsFor(securityType: Int): List<String> = listOf(
        when (securityType) {
            0 -> "OPEN"
            1 -> "WPA2"
            2 -> "WPA2" // WPA3 transition accepts WPA2 and WPA3 clients.
            3 -> "WPA3"
            4, 5 -> "OWE"
            else -> "WPA2"
        }
    )
}
