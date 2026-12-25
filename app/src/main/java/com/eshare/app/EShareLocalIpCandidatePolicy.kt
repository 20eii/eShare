package com.eshare.app

import java.util.Locale

/**
 * Keeps the host-interface preference used when advertising a local Sharing Area address.
 * Scores intentionally preserve the existing interface and subnet priorities.
 */
internal object EShareLocalIpCandidatePolicy {
    fun score(interfaceName: String, ipv4Address: String): Int? {
        val name = interfaceName.lowercase(Locale.US)
        if (name.startsWith("rmnet") || name.startsWith("tun") || name.startsWith("dummy")) {
            return null
        }

        var score = 0
        if (name.startsWith("ap") || name.contains("softap")) score += 100
        if (name.contains("swlan")) score += 90
        if (name == "wlan1") score += 80
        if (name == "wlan0") score += 10
        if (ipv4Address.startsWith("192.168.43.")) score += 50
        if (ipv4Address.startsWith("192.168.49.")) score += 50
        if (ipv4Address.startsWith("192.168.")) score += 20
        return score
    }
}
