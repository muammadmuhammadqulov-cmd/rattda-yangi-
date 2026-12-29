package uz.phoneadmin.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import java.io.File

class RecordingService : Service() {
    private var rec: MediaRecorder? = null
    companion object { @Volatile var lastFile: File? = null }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { stopSelf(); return START_NOT_STICKY }
        try { startForegroundCompat(1, notif()) } catch (e: Exception) { LogStore.add("REC", "startForeground: ${e.message}"); stopSelf(); return START_NOT_STICKY }
        try { rec?.stop(); rec?.release() } catch (_: Exception) {}
        rec = null
        val file = File(filesDir, "rec_${System.currentTimeMillis()}.m4a"); lastFile = file
        return try {
            rec = MediaRecorder().apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                prepare(); start()
            }
            START_STICKY
        } catch (e: Exception) {
            LogStore.add("REC", "MediaRecorder: ${e.message}")
            try { rec?.release() } catch (_: Exception) {}
            rec = null; lastFile = null; stopSelf(); START_NOT_STICKY
        }
    }

    private fun startForegroundCompat(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(id, notification)
    }

    private fun notif(): Notification {
        val ch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val c = NotificationChannel("r", "Yozish", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(c)
            "r"
        } else ""
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, ch) else @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setContentTitle("Audio yozilmoqda").setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
    }

    override fun onDestroy() { try { rec?.stop() } catch (_: Exception) {}; try { rec?.release() } catch (_: Exception) {}; rec = null; super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
}
