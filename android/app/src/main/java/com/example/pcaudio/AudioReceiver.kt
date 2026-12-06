package com.example.pcaudio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

class AudioReceiver(
    private val ip: String,
    private val port: Int,
    private val micPort: Int,
    private val micEnabled: Boolean,
    private val onStatus: (String) -> Unit,
    private val onDone: (AudioReceiver) -> Unit
) : Thread("AudioReceiver") {

    @Volatile private var running = true

    fun shutdown() {
        running = false
    }

    override fun run() {
        var socket: DatagramSocket? = null
        var track: AudioTrack? = null
        var addr: InetAddress? = null
        var mic: MicSender? = null
        try {
            socket = DatagramSocket()
            socket.soTimeout = 1000
            addr = InetAddress.getByName(ip)

            val buf = ByteArray(4096)
            var rate = 0
            var ch = 0
            var micRate = 0
            var attempt = 0

            // হ্যান্ডশেক: "hi" পাঠিয়ে sample rate, channel ও মাইকের rate নেওয়া
            while (running && rate == 0 && attempt < 5) {
                attempt++
                socket.send(DatagramPacket("hi".toByteArray(), 2, addr, port))
                try {
                    val p = DatagramPacket(buf, buf.size)
                    socket.receive(p)
                    val parts = String(p.data, 0, p.length).split(",")
                    if (parts.size >= 2) {
                        val r = parts[0].trim().toIntOrNull()
                        val c = parts[1].trim().toIntOrNull()
                        val m = parts.getOrNull(2)?.trim()?.toIntOrNull() ?: 0
                        if (r != null && c != null) {
                            rate = r
                            ch = c
                            micRate = m
                        }
                    }
                } catch (e: SocketTimeoutException) {
                    // আবার চেষ্টা
                }
            }

            if (rate == 0) {
                if (running) onStatus("পিসির সাথে কানেক্ট হয়নি। আইপি ও ফায়ারওয়াল চেক করুন")
                return
            }

            // মাইক চালু
            if (micEnabled) {
                if (micRate > 0) {
                    mic = MicSender(addr, micPort, micRate) { msg -> onStatus(msg) }
                    mic.start()
                    onStatus("কানেক্টেড ✅ স্পিকার + মাইক চালু")
                } else {
                    onStatus("কানেক্টেড ✅ শুধু স্পিকার (পিসিতে VB-Cable নেই, তাই মাইক বন্ধ)")
                }
            } else {
                onStatus("কানেক্টেড ✅ শুধু স্পিকার")
            }

            val mask = if (ch == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
            val minBuf = AudioTrack.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
            val t = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setChannelMask(mask)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 4)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
            track = t
            t.play()

            while (running) {
                try {
                    val p = DatagramPacket(buf, buf.size)
                    socket.receive(p)
                    if (p.length < 32) continue // দেরিতে আসা কনফিগ প্যাকেট বাদ
                    t.write(p.data, 0, p.length)
                } catch (e: SocketTimeoutException) {
                    // পিসিতে সাউন্ড না চললে প্যাকেট আসে না, এটা স্বাভাবিক
                }
            }
        } catch (e: Exception) {
            if (running) onStatus("এরর: ${e.message}")
        } finally {
            mic?.shutdown()
            try {
                if (socket != null && addr != null) {
                    socket.send(DatagramPacket("bye".toByteArray(), 3, addr, port))
                }
            } catch (_: Exception) {
            }
            try {
                track?.stop()
                track?.release()
            } catch (_: Exception) {
            }
            socket?.close()
            onDone(this)
        }
    }
}
