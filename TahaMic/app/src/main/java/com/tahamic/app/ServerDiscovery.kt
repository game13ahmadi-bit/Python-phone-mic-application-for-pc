package com.tahamic.app

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

object ServerDiscovery {
    private const val DISCOVERY_PORT = 8876
    private const val REQUEST = "TAHAMIC_DISCOVER"
    private const val RESPONSE_PREFIX = "TAHAMIC_SERVER|"

    /** Finds the PC by sending a UDP broadcast on each active IPv4 interface. */
    fun discover(timeoutMs: Int = 3500): String? {
        val broadcasts = linkedSetOf<InetAddress>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val network = interfaces.nextElement()
                if (!network.isUp || network.isLoopback) continue
                for (entry in network.interfaceAddresses) {
                    val address = entry.address
                    val broadcast = entry.broadcast
                    if (address is Inet4Address && address.isSiteLocalAddress && broadcast != null) {
                        broadcasts.add(broadcast)
                    }
                }
            }
        } catch (_: Exception) {
            // Fall back to the limited broadcast address below.
        }
        if (broadcasts.isEmpty()) broadcasts.add(InetAddress.getByName("255.255.255.255"))

        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.soTimeout = timeoutMs
            val request = REQUEST.toByteArray(Charsets.UTF_8)
            for (target in broadcasts) {
                try {
                    socket.send(DatagramPacket(request, request.size, target, DISCOVERY_PORT))
                } catch (_: Exception) {
                    // A device may have interfaces that do not support broadcast.
                }
            }

            val buffer = ByteArray(512)
            val packet = DatagramPacket(buffer, buffer.size)
            return try {
                socket.receive(packet)
                val response = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                if (response.startsWith(RESPONSE_PREFIX)) packet.address.hostAddress else null
            } catch (_: Exception) {
                null
            }
        }
    }
}
