package uz.phoneadmin.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class CameraService : Service() {
    companion object {
        private const val CH_ID = "cam_channel"
        private const val NOTIF_ID = 4
        @Volatile private var pendingCb: ((String, String?) -> Unit)? = null
        @Volatile private var pendingFront: Boolean = false
        private val liveFlag = AtomicBoolean(false)

        fun start(ctx: Context, front: Boolean, live: Boolean, cb: (String, String?) -> Unit) {
            if (live && liveFlag.get()) { cb("Kamera oqim allaqachon faol", null); return }
            pendingCb = cb; pendingFront = front; liveFlag.set(live)
            val i = Intent(ctx, CameraService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
            } catch (e: Exception) { pendingCb = null; liveFlag.set(false); cb("Kamera xizmatini boshlab bo'lmadi: ${e.message}", null) }
        }
        fun stopLive() { liveFlag.set(false) }
        fun isLive(): Boolean = liveFlag.get()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try { startForegroundCompat(NOTIF_ID, notif()) }
        catch (e: Exception) { LogStore.add("CAM", "startForeground: ${e.message}"); deliver("Kamera xizmati xato: ${e.message}", null); return START_NOT_STICKY }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { deliver("RUXSAT YO'Q: CAMERA", null); return START_NOT_STICKY }
        val cb = pendingCb; if (cb == null) { stopSelf(); return START_NOT_STICKY }
        val front = pendingFront; val live = liveFlag.get(); val helper = CameraHelper(this)
        if (live) {
            Thread {
                try {
                    var count = 0
                    while (liveFlag.get() && pendingCb != null && count < 500) {
                        val latch = CountDownLatch(1); var frame: String? = null
                        helper.capture(front) { b64 -> frame = b64; latch.countDown() }
                        var waited = 0
                        while (waited < 15000 && latch.count > 0 && liveFlag.get()) { latch.await(200, TimeUnit.MILLISECONDS); waited += 200 }
                        val f = frame; val currentCb = pendingCb
                        if (liveFlag.get() && currentCb != null) {
                            if (f != null) try { currentCb.invoke(f, "image/jpeg") } catch (_: Exception) {}
                            else try { currentCb.invoke("Kamera kadri olinmadi", null) } catch (_: Exception) {}
                        }
                        count++
                        if (liveFlag.get()) try { Thread.sleep(2000) } catch (_: InterruptedException) { break }
                    }
                } catch (e: Exception) { LogStore.add("CAM", "live loop: ${e.message}") }
                liveFlag.set(false); pendingCb = null; stopSelf()
            }.start()
        } else {
            helper.capture(front) { b64 -> if (b64 != null) deliver(b64, "image/jpeg") else deliver("Kamera rasmi olinmadi", null) }
        }
        return START_NOT_STICKY
    }

    private fun deliver(result: String, mime: String?) { val cb = pendingCb; pendingCb = null; try { cb?.invoke(result, mime) } catch (_: Exception) {}; stopSelf() }
    private fun startForegroundCompat(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
        else startForeground(id, notification)
    }
    private fun notif(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val c = NotificationChannel(CH_ID, "Kamera", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(c)
        }
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CH_ID) else @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setContentTitle("Kamera ishlatilmoqda").setContentText("Rasm olinmoqda...").setSmallIcon(android.R.drawable.ic_menu_camera).build()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
