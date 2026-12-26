package com.eshare.app

import android.util.Log
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections

/**
 * Isolated transport proof-of-concept for Wi-Fi Direct.
 *
 * This deliberately does not create a P2P group or touch SharingSession. Call it
 * only after Android reports groupFormed and supplies the Group Owner address.
 */
internal object EShareP2pSocketProbe {
    private const val TAG = "eShare-P2P-Probe"

    data class LocalAddress(
        val address: Inet4Address,
        val interfaceName: String,
        val prefixLength: Short
    )

    /**
     * Finds the local IPv4 address whose interface subnet contains the Group
     * Owner address. Uses the interface's real prefix length, not an assumed /24.
     */
    @Throws(IOException::class)
    fun findLocalAddress(groupOwnerAddress: InetAddress): LocalAddress {
        if (groupOwnerAddress !is Inet4Address || groupOwnerAddress.isAnyLocalAddress ||
            groupOwnerAddress.isLoopbackAddress || groupOwnerAddress.isLinkLocalAddress
        ) {
            throw IOException("Alamat Group Owner IPv4 tidak valid: $groupOwnerAddress")
        }

        val interfaces = try {
            Collections.list(NetworkInterface.getNetworkInterfaces())
        } catch (error: Exception) {
            throw IOException("Tidak bisa membaca interface jaringan.", error)
        }

        val matches = interfaces
            .filter { iface ->
                try {
                    iface.isUp && !iface.isLoopback
                } catch (_: Exception) {
                    false
                }
            }
            .flatMap { iface ->
                iface.interfaceAddresses.mapNotNull { item ->
                    val local = item.address as? Inet4Address ?: return@mapNotNull null
                    val prefix = item.networkPrefixLength
                    if (local.isAnyLocalAddress || local.isLoopbackAddress ||
                        local.isLinkLocalAddress || local == groupOwnerAddress ||
                        prefix.toInt() !in 1..32
                    ) return@mapNotNull null

                    if (sameSubnet(local, groupOwnerAddress, prefix)) {
                        LocalAddress(local, iface.name, prefix)
                    } else null
                }
            }

        // Android commonly exposes Wi-Fi Direct as p2p-wlan0-0. Prefer that
        // interface if infrastructure Wi-Fi happens to overlap the Group Owner
        // subnet, rather than silently selecting an unrelated route.
        return matches
            .sortedByDescending { candidate ->
                candidate.interfaceName.startsWith("p2p", ignoreCase = true) ||
                    candidate.interfaceName.contains("-p2p", ignoreCase = true)
            }
            .firstOrNull()
            ?: throw IOException(
                "Tidak ditemukan IP lokal satu subnet dengan Group Owner $groupOwnerAddress."
            )
    }

    /**
     * Finds the Group Owner's own P2P IPv4 address for binding the server.
     * Unlike a client, the GO address IS the local interface address, so it
     * must not be passed through findLocalAddress(), which intentionally
     * excludes the remote GO address.
     */
    @Throws(IOException::class)
    fun findGroupOwnerLocalAddress(groupOwnerAddress: InetAddress): LocalAddress {
        if (groupOwnerAddress !is Inet4Address || groupOwnerAddress.isAnyLocalAddress ||
            groupOwnerAddress.isLoopbackAddress || groupOwnerAddress.isLinkLocalAddress
        ) {
            throw IOException("Alamat IPv4 Group Owner tidak valid: $groupOwnerAddress")
        }

        val interfaces = try {
            Collections.list(NetworkInterface.getNetworkInterfaces())
        } catch (error: Exception) {
            throw IOException("Tidak bisa membaca interface jaringan.", error)
        }

        val matches = interfaces
            .filter { iface ->
                try { iface.isUp && !iface.isLoopback } catch (_: Exception) { false }
            }
            .flatMap { iface ->
                iface.interfaceAddresses.mapNotNull { item ->
                    val local = item.address as? Inet4Address ?: return@mapNotNull null
                    if (local != groupOwnerAddress || item.networkPrefixLength.toInt() !in 1..32) {
                        return@mapNotNull null
                    }
                    LocalAddress(local, iface.name, item.networkPrefixLength)
                }
            }

        return matches
            .sortedByDescending { candidate ->
                candidate.interfaceName.startsWith("p2p", ignoreCase = true) ||
                    candidate.interfaceName.contains("-p2p", ignoreCase = true)
            }
            .firstOrNull()
            ?: throw IOException(
                "Alamat Group Owner $groupOwnerAddress belum terpasang pada interface lokal."
            )
    }

    @Throws(IOException::class)
    fun openClientSocket(
        groupOwnerAddress: InetAddress,
        port: Int,
        connectTimeoutMs: Int
    ): Socket {
        require(port in 1..65535) { "Port tidak valid." }
        require(connectTimeoutMs > 0) { "Connect timeout harus lebih dari 0." }
        val local = findLocalAddress(groupOwnerAddress)
        val socket = Socket()
        try {
            socket.bind(InetSocketAddress(local.address, 0))
            socket.connect(InetSocketAddress(groupOwnerAddress, port), connectTimeoutMs)
            Log.i(
                TAG,
                "P2P client connected iface=${local.interfaceName}/${local.address}/${local.prefixLength}, " +
                    "local=${socket.localSocketAddress}, remote=${socket.remoteSocketAddress}"
            )
            return socket
        } catch (error: Exception) {
            runCatching { socket.close() }
            Log.e(
                TAG,
                "P2P client connect failed iface=${local.interfaceName}, local=${local.address}, " +
                    "remote=$groupOwnerAddress:$port",
                error
            )
            if (error is IOException) throw error
            throw IOException("Gagal membuka socket melalui interface P2P.", error)
        }
    }

    @Throws(IOException::class)
    fun openServerSocket(localP2pAddress: InetAddress, port: Int, backlog: Int = 16): ServerSocket {
        require(port in 1..65535) { "Port tidak valid." }
        require(localP2pAddress is Inet4Address && !localP2pAddress.isAnyLocalAddress) {
            "Alamat listener P2P harus berupa IPv4 lokal yang valid."
        }
        return ServerSocket(port, backlog, localP2pAddress).also {
            Log.i(TAG, "P2P server listening local=${it.localSocketAddress}, backlog=$backlog")
        }
    }

    internal fun sameSubnet(first: Inet4Address, second: Inet4Address, prefixLength: Short): Boolean {
        val a = first.address
        val b = second.address
        val fullBytes = prefixLength.toInt() / 8
        val remainingBits = prefixLength.toInt() % 8
        for (index in 0 until fullBytes) {
            if (a[index] != b[index]) return false
        }
        if (remainingBits == 0) return true
        val mask = (0xFF shl (8 - remainingBits)) and 0xFF
        return (a[fullBytes].toInt() and 0xFF and mask) ==
            (b[fullBytes].toInt() and 0xFF and mask)
    }
}
