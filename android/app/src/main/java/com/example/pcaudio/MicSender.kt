package com.example.pcaudio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/** ফোনের মাইক থেকে সাউন্ড নিয়ে পিসিতে UDP দিয়ে পাঠায় (mono, 16-bit PCM) */
class MicSender(
    private val addr: InetAddress,
    private val port: Int,
    private val rate: Int,
    private val onError: (String) -> Unit
) : Thread("MicSender") {

    @Volatile private var running = true

    fun shutdown() {
        running = false
    }

    @SuppressLint("MissingPermission")
    override fun run() {
        var rec: AudioRecord? = null
        var sock: DatagramSocket? = null
        try {
            val chunk = rate / 100 * 2 // ~10ms, bytes
            val minBuf = AudioRecord.getMinBufferSize(
                rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            val r = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, chunk * 4)
            )
            rec = r
            if (r.state != AudioRecord.STATE_INITIALIZED) {
                onError("মাইক চালু করা যায়নি")
                return
            }
            sock = DatagramSocket()
            r.startRecording()
            val buf = ByteArray(chunk)
            while (running) {
                val n = r.read(buf, 0, buf.size)
                if (n > 0) sock.send(DatagramPacket(buf, n, addr, port))
            }
        } catch (e: Exception) {
            if (running) onError("মাইক এরর: ${e.message}")
        } finally {
            try {
                rec?.stop()
            } catch (_: Exception) {
            }
            rec?.release()
            sock?.close()
        }
    }
}
