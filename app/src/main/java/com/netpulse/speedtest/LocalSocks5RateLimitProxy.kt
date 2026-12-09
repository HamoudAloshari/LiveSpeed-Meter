package com.netpulse.speedtest

import android.net.VpnService
import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * Small loopback SOCKS5 direct-connect relay used behind hev tun2socks.
 * TCP CONNECT streams and UDP ASSOCIATE datagrams are forwarded using sockets
 * protected from this app's own VPN. Rate limits are aggregate bytes/second.
 */
internal class LocalSocks5RateLimitProxy(
    private val vpn: VpnService,
    private val port: Int,
    downloadBytesPerSecond: Long,
    uploadBytesPerSecond: Long
) : Closeable {
    private val running = AtomicBoolean(false)
    private val workers = Executors.newCachedThreadPool()
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
    private val activeDatagrams = ConcurrentHashMap.newKeySet<DatagramSocket>()
    private var server: ServerSocket? = null
    private val downLimiter = TokenBucket(downloadBytesPerSecond)
    private val upLimiter = TokenBucket(uploadBytesPerSecond)

    fun start() {
        if (!running.compareAndSet(false, true)) return
        server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 64)
        }
        workers.execute {
            while (running.get()) {
                try {
                    val client = server?.accept() ?: break
                    activeSockets.add(client)
                    workers.execute {
                        try { handleClient(client) } finally { activeSockets.remove(client) }
                    }
                } catch (e: SocketException) {
                    if (running.get()) Log.e(TAG, "SOCKS accept failed", e)
                } catch (e: Exception) {
                    if (running.get()) Log.e(TAG, "SOCKS server error", e)
                }
            }
        }
    }

    private fun handleClient(client: Socket) {
        client.use { local ->
            local.soTimeout = 0
            val input = DataInputStream(BufferedInputStream(local.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(local.getOutputStream()))
            try {
                if (input.readUnsignedByte() != 5) return
                val methods = input.readUnsignedByte()
                repeat(methods) { input.readUnsignedByte() }
                output.write(byteArrayOf(5, 0)); output.flush()
                if (input.readUnsignedByte() != 5) return
                val command = input.readUnsignedByte()
                input.readUnsignedByte() // RSV
                val atyp = input.readUnsignedByte()
                val host = readAddress(input, atyp) ?: run { reply(output, 8); return }
                val targetPort = input.readUnsignedShort()
                when (command) {
                    1 -> handleConnect(local, output, host, targetPort)
                    3 -> handleUdpAssociate(local, input, output)
                    else -> reply(output, 7)
                }
            } catch (_: EOFException) {
            } catch (e: Exception) {
                Log.w(TAG, "SOCKS client ended", e)
            }
        }
    }

    private fun handleConnect(local: Socket, out: DataOutputStream, host: String, targetPort: Int) {
        val remote = Socket()
        activeSockets.add(remote)
        try {
            if (!vpn.protect(remote)) throw SocketException("Could not protect upstream socket")
            remote.tcpNoDelay = true
            remote.connect(InetSocketAddress(host, targetPort), 10000)
            reply(out, 0)
            val a = workers.submit { copyLimited(local, remote, upLimiter) }
            copyLimited(remote, local, downLimiter)
            try { a.get() } catch (_: Exception) {}
        } catch (e: Exception) {
            try { reply(out, 5) } catch (_: Exception) {}
            Log.d(TAG, "SOCKS connect failed: ${e.message}")
        } finally {
            activeSockets.remove(remote)
            try { remote.close() } catch (_: Exception) {}
        }
    }

    private fun handleUdpAssociate(tcp: Socket, input: DataInputStream, out: DataOutputStream) {
        val relay = DatagramSocket(null)
        activeDatagrams.add(relay)
        try {
            if (!vpn.protect(relay)) throw SocketException("Could not protect UDP relay")
            relay.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
            val addr = relay.localAddress.address
            out.write(byteArrayOf(5, 0, 0, 1))
            out.write(addr.copyOf(4))
            out.writeShort(relay.localPort); out.flush()
            workers.execute {
                try { while (input.read() != -1) { } } catch (_: Exception) {
                } finally { relay.close() }
            }
            val buffer = ByteArray(65507)
            val packet = DatagramPacket(buffer, buffer.size)
            while (running.get() && !tcp.isClosed && !relay.isClosed) {
                relay.soTimeout = 1000
                try {
                    packet.length = buffer.size
                    relay.receive(packet)
                    if (packet.length < 10) continue
                    val data = packet.data
                    if (data[0].toInt() != 0 || data[1].toInt() != 0) continue
                    val atyp = data[3].toInt() and 0xff
                    var offset = 4
                    val host: String
                    when (atyp) {
                        1 -> { host = InetAddress.getByAddress(data.copyOfRange(offset, offset + 4)).hostAddress; offset += 4 }
                        3 -> { val n = data[offset++].toInt() and 0xff; host = String(data, offset, n, Charsets.US_ASCII); offset += n }
                        4 -> { host = InetAddress.getByAddress(data.copyOfRange(offset, offset + 16)).hostAddress; offset += 16 }
                        else -> continue
                    }
                    if (offset + 2 > packet.length) continue
                    val destPort = ((data[offset].toInt() and 0xff) shl 8) or (data[offset + 1].toInt() and 0xff)
                    offset += 2
                    val payloadSize = packet.length - offset
                    if (payloadSize <= 0) continue
                    val remote = DatagramSocket(null)
                    activeDatagrams.add(remote)
                    try {
                        if (!vpn.protect(remote)) continue
                        remote.soTimeout = 5000
                        upLimiter.acquire(payloadSize)
                        remote.send(DatagramPacket(data, offset, payloadSize, InetSocketAddress(host, destPort)))
                        val responseData = ByteArray(65507)
                        val response = DatagramPacket(responseData, responseData.size)
                        remote.receive(response)
                        downLimiter.acquire(response.length)
                        val source = response.address.address
                        val header = ByteArray(4 + source.size + 2 + response.length)
                        header[0] = 0; header[1] = 0; header[2] = 0
                        header[3] = if (source.size == 4) 1 else 4
                        System.arraycopy(source, 0, header, 4, source.size)
                        val p = 4 + source.size
                        header[p] = (response.port ushr 8).toByte(); header[p + 1] = response.port.toByte()
                        System.arraycopy(responseData, 0, header, p + 2, response.length)
                        val clientAddress = packet.address
                        val clientPort = packet.port
                        relay.send(DatagramPacket(header, header.size, clientAddress, clientPort))
                    } catch (_: Exception) {
                    } finally { activeDatagrams.remove(remote); remote.close() }
                } catch (_: java.net.SocketTimeoutException) {
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "UDP association closed: ${e.message}")
        } finally { activeDatagrams.remove(relay); relay.close() }
    }

    private fun copyLimited(from: Socket, to: Socket, limiter: TokenBucket) {
        val buffer = ByteArray(4096)
        try {
            val input = from.getInputStream()
            val output = to.getOutputStream()
            while (running.get()) {
                val count = input.read(buffer)
                if (count < 0) break
                var offset = 0
                while (offset < count && running.get()) {
                    val chunk = minOf(1024, count - offset)
                    limiter.acquire(chunk)
                    output.write(buffer, offset, chunk)
                    output.flush()
                    offset += chunk
                }
            }
        } catch (_: Exception) {
        } finally {
            try { to.shutdownOutput() } catch (_: Exception) {}
        }
    }

    private fun readAddress(input: DataInputStream, atyp: Int): String? = try {
        when (atyp) {
            1 -> ByteArray(4).also(input::readFully).let { InetAddress.getByAddress(it).hostAddress }
            3 -> ByteArray(input.readUnsignedByte()).also(input::readFully).toString(Charsets.US_ASCII)
            4 -> ByteArray(16).also(input::readFully).let { InetAddress.getByAddress(it).hostAddress }
            else -> null
        }
    } catch (_: Exception) { null }

    private fun reply(out: DataOutputStream, code: Int) {
        out.write(byteArrayOf(5, code.toByte(), 0, 1, 0, 0, 0, 0, 0, 0)); out.flush()
    }

    override fun close() {
        if (!running.getAndSet(false)) return
        try { server?.close() } catch (_: Exception) {}
        activeSockets.forEach { try { it.close() } catch (_: Exception) {} }
        activeDatagrams.forEach { try { it.close() } catch (_: Exception) {} }
        workers.shutdownNow()
    }

    private class TokenBucket(private val bytesPerSecond: Long) {
        private var nextNanos = System.nanoTime()
        @Synchronized fun acquire(bytes: Int) {
            if (bytesPerSecond <= 0L || bytes <= 0) return
            val now = System.nanoTime()
            val start = max(now, nextNanos)
            val duration = (bytes.toDouble() * 1_000_000_000.0 / bytesPerSecond).toLong()
            nextNanos = start + duration
            val wait = nextNanos - now
            if (wait > 0) {
                val millis = wait / 1_000_000
                val nanos = (wait % 1_000_000).toInt()
                try { Thread.sleep(millis, nanos) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
            }
        }
    }

    companion object { private const val TAG = "LocalSocks5Proxy" }
}
