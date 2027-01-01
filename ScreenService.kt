package uz.phoneadmin.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Base64
import java.io.ByteArrayOutputStream

class ScreenService : Service() {
    private var proj: MediaProjection? = null
    private var vd: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var bgHandler: Handler? = null
    @Volatile private var latestBitmap: Bitmap? = null
    private var lastBmpTime = 0L
    private val lock = Any()

    companion object {
        @Volatile var instance: ScreenService? = null
        fun isReady(): Boolean = instance?.proj != null
    }

    override fun onCreate() { super.onCreate(); instance = this }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try { startForegroundCompat(2, notif()) } catch (e: Exception) { LogStore.add("SCR", "startForeground: ${e.message}"); stopSelf(); return START_NOT_STICKY }
        val code = intent?.getIntExtra("code", 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) intent?.getParcelableExtra("data", Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra("data")
        if (code == 0 || data == null) { stopSelf(); return START_NOT_STICKY }
        if (proj != null) return START_STICKY
        return try {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            proj = mpm.getMediaProjection(code, data)
            proj?.registerCallback(object : MediaProjection.Callback() { override fun onStop() { cleanup(); stopSelf() } }, null)
            val dm = resources.displayMetrics
            reader = ImageReader.newInstance(dm.widthPixels, dm.heightPixels, PixelFormat.RGBA_8888, 3)
            handlerThread = HandlerThread("ScreenCaptureThread").also { it.start() }
            bgHandler = Handler(handlerThread!!.looper)
            reader?.setOnImageAvailableListener({ r ->
                var img: Image? = null
                try {
                    img = r.acquireLatestImage()
                    if (img != null) {
                        val now = System.currentTimeMillis()
                        if (now - lastBmpTime >= 120 || latestBitmap == null) {
                            val bmp = imageToBitmap(img)
                            synchronized(lock) { latestBitmap?.recycle(); latestBitmap = bmp; lastBmpTime = now }
                        }
                    }
                } catch (_: Throwable) {} finally { try { img?.close() } catch (_: Throwable) {} }
            }, bgHandler)
            vd = proj?.createVirtualDisplay("PhoneAdminScreen", dm.widthPixels, dm.heightPixels, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader?.surface, null, bgHandler)
            START_STICKY
        } catch (e: Throwable) { LogStore.add("SCR", "createVirtualDisplay: ${e.message}"); cleanup(); stopSelf(); START_NOT_STICKY }
    }

    private fun imageToBitmap(img: Image): Bitmap {
        val plane = img.planes[0]
        val buffer = plane.buffer
        buffer.rewind()
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * img.width
        val widthWithPadding = img.width + rowPadding / pixelStride
        val rawBitmap = Bitmap.createBitmap(widthWithPadding, img.height, Bitmap.Config.ARGB_8888)
        rawBitmap.copyPixelsFromBuffer(buffer)
        if (rowPadding == 0) return rawBitmap
        val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, img.width, img.height)
        rawBitmap.recycle()
        return cropped
    }

    fun capture(): String? {
        var bmp: Bitmap? = null
        synchronized(lock) { bmp = latestBitmap?.copy(Bitmap.Config.ARGB_8888, false) }
        if (bmp == null) {
            for (i in 0 until 20) {
                try { Thread.sleep(100) } catch (_: InterruptedException) {}
                synchronized(lock) { bmp = latestBitmap?.copy(Bitmap.Config.ARGB_8888, false) }
                if (bmp != null) break
            }
        }
        val b = bmp ?: return null
        return try {
            val out = ByteArrayOutputStream()
            b.compress(Bitmap.CompressFormat.JPEG, 85, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Throwable) { null } finally { try { b.recycle() } catch (_: Throwable) {} }
    }

    private fun startForegroundCompat(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(id, notification)
    }

    private fun notif(): Notification {
        val channelId = "screen_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val c = NotificationChannel(channelId, "Ekran uzatish", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(c)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, channelId) else @Suppress("DEPRECATION") Notification.Builder(this)
        return builder.setContentTitle("Ekran tayyor").setContentText("PhoneAdmin ekranni kuzatmoqda").setSmallIcon(android.R.drawable.ic_menu_view).build()
    }

    private fun cleanup() {
        try { vd?.release() } catch (_: Throwable) {}; vd = null
        try { reader?.setOnImageAvailableListener(null, null) } catch (_: Throwable) {}; try { reader?.close() } catch (_: Throwable) {}; reader = null
        try { proj?.stop() } catch (_: Throwable) {}; proj = null
        synchronized(lock) { try { latestBitmap?.recycle() } catch (_: Throwable) {}; latestBitmap = null }
        try { handlerThread?.quitSafely() } catch (_: Throwable) {}; handlerThread = null; bgHandler = null
    }

    override fun onDestroy() { cleanup(); instance = null; super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
}
