package com.streamdesk

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/** Gửi "magic packet" để đánh thức PC qua mạng LAN. Phải gọi ngoài main thread. */
object WakeOnLan {
    fun send(mac: String, broadcast: String?) {
        val macBytes = mac.split(":", "-").map { it.toInt(16).toByte() }.toByteArray()
        require(macBytes.size == 6) { "MAC không hợp lệ: $mac" }
        val packet = ByteArray(6) { 0xFF.toByte() } + ByteArray(16 * 6) { macBytes[it % 6] }
        DatagramSocket().use { s ->
            s.broadcast = true
            for (addr in listOfNotNull("255.255.255.255", broadcast).distinct()) {
                val ip = InetAddress.getByName(addr)
                for (port in intArrayOf(9, 7)) {
                    repeat(3) { s.send(DatagramPacket(packet, packet.size, ip, port)) }
                }
            }
        }
    }
}
