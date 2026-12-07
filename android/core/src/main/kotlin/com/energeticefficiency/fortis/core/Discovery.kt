package com.energeticefficiency.fortis.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/** A Solarman logger answering the LAN discovery probe (UDP 48899). */
data class DiscoveredLogger(val ip: String, val mac: String, val serial: Long)

object Discovery {
    const val PORT = 48899
    private val MESSAGES = listOf("WIFIKIT-214028-READ", "HF-A11ASSISTHREAD")

    fun parse(reply: String): DiscoveredLogger? {
        val parts = reply.trim().split(",")
        if (parts.size != 3 || parts[2].isEmpty() || !parts[2].all { it.isDigit() }) return null
        return DiscoveredLogger(parts[0], parts[1], parts[2].toLong())
    }

    /** Broadcast (or unicast to [target]) the probe and collect replies for [timeoutMs]. */
    suspend fun discover(target: String = "255.255.255.255", timeoutMs: Int = 2000): List<DiscoveredLogger> =
        withContext(Dispatchers.IO) {
            val found = linkedMapOf<String, DiscoveredLogger>()
            DatagramSocket().use { socket ->
                socket.broadcast = true
                val address = InetAddress.getByName(target)
                for (m in MESSAGES) {
                    val bytes = m.toByteArray()
                    socket.send(DatagramPacket(bytes, bytes.size, address, PORT))
                }
                val deadline = System.currentTimeMillis() + timeoutMs
                val buf = ByteArray(512)
                while (true) {
                    val left = deadline - System.currentTimeMillis()
                    if (left <= 0) break
                    socket.soTimeout = left.toInt()
                    val packet = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        break
                    }
                    parse(String(packet.data, 0, packet.length, Charsets.US_ASCII))?.let { found[it.ip] = it }
                }
            }
            found.values.toList()
        }
}
