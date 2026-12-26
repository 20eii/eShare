package com.eshare.app

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class EShareP2pInvitePayloadTest {
    @Test fun roundTripsVersionTwoInviteWithoutIp() {
        val raw = EShareP2pInvitePayload.build("DIRECT-eShare-1234", "eSharePass123", 38971)
        val json = JSONObject(raw)
        assertEquals(2, json.getInt("v"))
        assertEquals("p2p", json.getString("mode"))
        assertFalse(json.has("ip"))
        assertFalse(json.has("host"))
        assertEquals(
            EShareP2pInvitePayload.Invite("DIRECT-eShare-1234", "eSharePass123", 38971),
            EShareP2pInvitePayload.parse(raw)
        )
    }

    @Test fun rejectsWrongVersionAndMode() {
        assertNull(EShareP2pInvitePayload.parse("""{"v":1,"mode":"p2p","ssid":"DIRECT-a","passphrase":"12345678","port":1234}"""))
        assertNull(EShareP2pInvitePayload.parse("""{"v":2,"mode":"hotspot","ssid":"DIRECT-a","passphrase":"12345678","port":1234}"""))
    }

    @Test fun rejectsInvalidSsidPassphraseAndPort() {
        assertNull(EShareP2pInvitePayload.parse("""{"v":2,"mode":"p2p","ssid":"eshare","passphrase":"12345678","port":1234}"""))
        assertNull(EShareP2pInvitePayload.parse("""{"v":2,"mode":"p2p","ssid":"DIRECT-a","passphrase":"short","port":1234}"""))
        assertNull(EShareP2pInvitePayload.parse("""{"v":2,"mode":"p2p","ssid":"DIRECT-a","passphrase":"12345678","port":65536}"""))
    }

    @Test fun buildRejectsInvalidInputs() {
        assertThrows(IllegalArgumentException::class.java) {
            EShareP2pInvitePayload.build("DIRECT-" + "x".repeat(30), "12345678", 1234)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EShareP2pInvitePayload.build("DIRECT-a", "1234567", 1234)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EShareP2pInvitePayload.build("DIRECT-a", "12345678", 0)
        }
    }
}
