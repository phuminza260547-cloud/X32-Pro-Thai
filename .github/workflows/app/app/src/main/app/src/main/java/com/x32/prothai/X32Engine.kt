package com.x32.prothai

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.random.Random

class X32Engine(
    private val onParameterUpdated: (String, Float?, Int?, String?) -> Unit,
    private val onMeterUpdated: (FloatArray) -> Unit
) {
    private val port = 10023
    private var socket: DatagramSocket? = null
    private var mixerAddress: InetAddress? = null
    private var isRunning = false
    var isOfflineDemo = true
    val stateMap = ConcurrentHashMap<String, Any>()

    init {
        for (i in 1..32) {
            val ch = String.format("%02d", i)
            stateMap["/ch/$ch/mix/fader"] = 0.75f
            stateMap["/ch/$ch/mix/on"] = 1
            for (b in 1..4) {
                stateMap["/ch/$ch/eq/$b/f"] = 0.2f * b
                stateMap["/ch/$ch/eq/$b/g"] = 0.5f
            }
        }
    }

    fun connect(ip: String, offline: Boolean) {
        stop()
        isOfflineDemo = offline
        isRunning = true

        if (isOfflineDemo) {
            thread {
                val levels = FloatArray(32)
                while (isRunning && isOfflineDemo) {
                    for (i in 0 until 32) {
                        val ch = String.format("%02d", i + 1)
                        val fader = (stateMap["/ch/$ch/mix/fader"] as? Float) ?: 0f
                        val isOn = (stateMap["/ch/$ch/mix/on"] as? Int) ?: 1
                        levels[i] = if (isOn == 1) fader * Random.nextFloat() else 0f
                    }
                    onMeterUpdated(levels)
                    Thread.sleep(60)
                }
            }
            return
        }

        thread {
            try {
                mixerAddress = InetAddress.getByName(ip)
                socket = DatagramSocket()

                thread {
                    val buffer = ByteArray(4096)
                    while (isRunning && !isOfflineDemo) {
                        try {
                            val packet = DatagramPacket(buffer, buffer.size)
                            socket?.receive(packet)
                            parseOscPacket(packet.data, packet.length)
                        } catch (e: Exception) {
                            if (isRunning) e.printStackTrace()
                        }
                    }
                }

                var count = 0
                while (isRunning && !isOfflineDemo) {
                    if (count % 100 == 0) sendRaw(padString("/xremote"))
                    sendRaw(padString("/meters") + padString(",s") + padString("/meters/1"))
                    count++
                    Thread.sleep(50)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun setFloat(address: String, value: Float) {
        stateMap[address] = value
        onParameterUpdated(address, value, null, null)
        if (!isOfflineDemo) {
            thread {
                val data = padString(address) + padString(",f") +
                        ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putFloat(value).array()
                sendRaw(data)
            }
        }
    }

    fun setInt(address: String, value: Int) {
        stateMap[address] = value
        onParameterUpdated(address, null, value, null)
        if (!isOfflineDemo) {
            thread {
                val data = padString(address) + padString(",i") +
                        ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(value).array()
                sendRaw(data)
            }
        }
    }

    private fun sendRaw(data: ByteArray) {
        try {
            val addr = mixerAddress ?: return
            socket?.send(DatagramPacket(data, data.size, addr, port))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun parseOscPacket(data: ByteArray, length: Int) {
        val addrEnd = data.indexOf(0.toByte())
        if (addrEnd <= 0) return
        val address = String(data, 0, addrEnd, Charsets.UTF_8)
        val tagStart = (addrEnd + 4) and -4
        if (tagStart >= length || data[tagStart] != ','.code.toByte()) return
        var tagEnd = tagStart
        while (tagEnd < length && data[tagEnd] != 0.toByte()) tagEnd++
        val typeTag = String(data, tagStart, tagEnd - tagStart, Charsets.UTF_8)
        val dataStart = (tagEnd + 4) and -4

        if (address == "/meters/1" && typeTag == ",b") {
            val blobSize = ByteBuffer.wrap(data, dataStart, 4).order(ByteOrder.BIG_ENDIAN).int
            val floatCount = (blobSize - 4) / 4
            val buf = ByteBuffer.wrap(data, dataStart + 8, floatCount * 4).order(ByteOrder.LITTLE_ENDIAN)
            onMeterUpdated(FloatArray(floatCount) { abs(buf.float) })
            return
        }

        when (typeTag) {
            ",f" -> {
                val v = ByteBuffer.wrap(data, dataStart, 4).order(ByteOrder.BIG_ENDIAN).float
                stateMap[address] = v
                onParameterUpdated(address, v, null, null)
            }
            ",i" -> {
                val v = ByteBuffer.wrap(data, dataStart, 4).order(ByteOrder.BIG_ENDIAN).int
                stateMap[address] = v
                onParameterUpdated(address, null, v, null)
            }
        }
    }

    fun stop() {
        isRunning = false
        socket?.close()
    }

    private fun padString(str: String): ByteArray {
        val raw = str.toByteArray(Charsets.UTF_8)
        return raw + ByteArray(4 - (raw.size % 4))
    }
}
