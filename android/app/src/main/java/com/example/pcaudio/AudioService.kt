package com.example.pcaudio

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager

class AudioService : Service() {

    companion object {
        const val EXTRA_IP = "ip"
        const val EXTRA_MIC = "mic"
        const val ACTION_STOP = "com.example.pcaudio.STOP"
        const val PORT = 5005
        const val MIC_PORT = 5006
        private const val CHANNEL_ID = "pcaudio"

        @Volatile var isRunning = false
        @Volatile var status = "বন্ধ"
    }

    private var receiver: AudioReceiver? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        status = "কানেক্ট হচ্ছে..."
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            status = "বন্ধ"
            stopSelf()
            return START_NOT_STICKY
        }

        val micWanted = intent?.getBooleanExtra(EXTRA_MIC, false) == true &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        startAsForeground(micWanted)

        val ip = intent?.getStringExtra(EXTRA_IP)
        if (ip.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        acquireLocks()
        receiver?.shutdown()
        val r = AudioReceiver(
            ip, PORT, MIC_PORT, micWanted,
            onStatus = { msg -> status = msg },
            onDone = { done -> handler.post { if (receiver === done) stopSelf() } }
        )
        receiver = r
        r.start()
        return START_NOT_STICKY
    }

    private fun startAsForeground(mic: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "PC Audio", NotificationManager.IMPORTANCE_LOW)
        )

        val stopPi = PendingIntent.getService(
            this, 0,
            Intent(this, AudioService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openPi = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val n = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(if (mic) "ফোন এখন পিসির স্পিকার + মাইক" else "পিসির সাউন্ড ফোনে চলছে")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openPi)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_pause),
                    "বন্ধ করুন",
                    stopPi
                ).build()
            )
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            if (Build.VERSION.SDK_INT >= 30 && mic) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(1, n, type)
        } else {
            startForeground(1, n)
        }
    }

    private fun acquireLocks() {
        if (wifiLock == null) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val mode = if (Build.VERSION.SDK_INT >= 29)
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            else
                @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF
            wifiLock = wm.createWifiLock(mode, "pcaudio:wifi").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pcaudio:cpu").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    override fun onDestroy() {
        receiver?.shutdown()
        receiver = null
        wifiLock?.let { if (it.isHeld) it.release() }
        wakeLock?.let { if (it.isHeld) it.release() }
        wifiLock = null
        wakeLock = null
        isRunning = false
        super.onDestroy()
    }
}
