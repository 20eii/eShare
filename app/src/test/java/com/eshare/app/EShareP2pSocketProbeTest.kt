package com.eshare.app

import java.net.Inet4Address
import java.net.InetAddress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EShareP2pSocketProbeTest {
    private fun ipv4(value: String): Inet4Address =
        InetAddress.getByName(value) as Inet4Address

    @Test
    fun sameSubnetUsesActualPrefixLength() {
        assertTrue(
            EShareP2pSocketProbe.sameSubnet(
                ipv4("192.168.49.2"),
                ipv4("192.168.49.1"),
                24
            )
        )
        assertFalse(
            EShareP2pSocketProbe.sameSubnet(
                ipv4("192.168.49.2"),
                ipv4("192.168.50.1"),
                24
            )
        )
        assertTrue(
            EShareP2pSocketProbe.sameSubnet(
                ipv4("10.20.1.2"),
                ipv4("10.20.200.9"),
                16
            )
        )
    }

    @Test
    fun sameSubnetHandlesNarrowPrefixes() {
        assertTrue(
            EShareP2pSocketProbe.sameSubnet(
                ipv4("192.0.2.10"),
                ipv4("192.0.2.11"),
                31
            )
        )
        assertTrue(
            EShareP2pSocketProbe.sameSubnet(
                ipv4("192.0.2.10"),
                ipv4("192.0.2.10"),
                32
            )
        )
        assertFalse(
            EShareP2pSocketProbe.sameSubnet(
                ipv4("192.0.2.10"),
                ipv4("192.0.2.11"),
                32
            )
        )
    }

    @Test
    fun sameSubnetHandlesSingleBitPrefix() {
        assertTrue(
            EShareP2pSocketProbe.sameSubnet(
                ipv4("128.10.20.1"),
                ipv4("200.1.2.3"),
                1
            )
        )
        assertFalse(
            EShareP2pSocketProbe.sameSubnet(
                ipv4("128.10.20.1"),
                ipv4("127.1.2.3"),
                1
            )
        )
    }
}
