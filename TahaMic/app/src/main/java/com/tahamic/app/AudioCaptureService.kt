package com.tahamic.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

class AudioCaptureService : Service() {
    private val running = AtomicBoolean(false)
    @Volatile private var activeSocket: Socket? = null
    @Volatile private var worker: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopStreaming()
            ACTION_START -> {
                val host = intent.getStringExtra(EXTRA_HOST)
                if (host.isNullOrBlank()) {
                    publishStatus("آدرس کامپیوتر معتبر نیست.")
                    stopSelf()
                } else if (running.compareAndSet(false, true)) {
                    startForegroundCompat(host)
                    acquireWakeLock()
                    worker = Thread({ streamToPc(host) }, "TahaMic-AudioSender").also { it.start() }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(host: String) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "TahaMic microphone", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }.setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("TahaMic فعال است")
            .setContentText("در حال ارسال صدای میکروفون به $host")
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun streamToPc(host: String) {
        var recorder: AudioRecord? = null
        var socket: Socket? = null
        try {
            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) throw IllegalStateException("اندازهٔ بافر صوتی پشتیبانی نمی‌شود: $minBuffer")

            socket = Socket()
            activeSocket = socket
            socket.tcpNoDelay = true
            socket.keepAlive = true
            socket.connect(InetSocketAddress(host, TCP_PORT), 5000)
            publishStatus("به $host وصل شد؛ در حال آماده‌سازی میکروفون…")

            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer * 2, FRAME_BYTES * 4)
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("میکروفون راه‌اندازی نشد.")

            val output = socket.getOutputStream()
            val buffer = ByteArray(FRAME_BYTES)
            recorder.startRecording()
            publishStatus("میکروفون روشن است؛ صدا در حال ارسال است.")

            while (running.get()) {
                val count = recorder.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                if (count > 0) {
                    output.write(buffer, 0, count)
                } else if (count < 0) {
                    throw IllegalStateException("خطای دریافت صدا از میکروفون: $count")
                }
            }
        } catch (e: Exception) {
            if (running.get()) publishStatus("خطا: ${e.localizedMessage ?: e.javaClass.simpleName}")
        } finally {
            running.set(false)
            try { recorder?.stop() } catch (_: Exception) { }
            try { recorder?.release() } catch (_: Exception) { }
            try { socket?.close() } catch (_: Exception) { }
            activeSocket = null
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            publishStatus("ارسال صدا متوقف شد.")
        }
    }

    private fun stopStreaming() {
        running.set(false)
        try { activeSocket?.close() } catch (_: Exception) { }
        worker?.interrupt()
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        publishStatus("میکروفون متوقف شد.")
        stopSelf()
    }

    private fun acquireWakeLock() {
        try {
            val power = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TahaMic::AudioStream").also {
                it.acquire(4 * 60 * 60 * 1000L)
            }
        } catch (_: Exception) { }
    }

    private fun releaseWakeLock() {
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) { }
        wakeLock = null
    }

    private fun publishStatus(message: String) {
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra(EXTRA_STATUS, message))
    }

    override fun onDestroy() {
        running.set(false)
        try { activeSocket?.close() } catch (_: Exception) { }
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.tahamic.app.action.START"
        const val ACTION_STOP = "com.tahamic.app.action.STOP"
        const val ACTION_STATUS = "com.tahamic.app.action.STATUS"
        const val EXTRA_HOST = "host"
        const val EXTRA_STATUS = "status"
        private const val CHANNEL_ID = "tahamic_audio"
        private const val NOTIFICATION_ID = 8875
        private const val TCP_PORT = 8875
        private const val SAMPLE_RATE = 48000
        private const val FRAME_BYTES = 1920 // 20 ms, mono, PCM 16-bit at 48 kHz
    }
}
