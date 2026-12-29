package uz.phoneadmin.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class CameraHelper(private val ctx: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private class SimpleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
        fun start() {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        fun stop() {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
    }

    companion object {
        private val exec: ExecutorService = Executors.newSingleThreadExecutor()
        private val busy = AtomicBoolean(false)
    }

    fun capture(front: Boolean, cb: (String?) -> Unit) {
        if (!busy.compareAndSet(false, true)) {
            LogStore.add("CAM", "capture: busy")
            cb(null); return
        }
        mainHandler.post {
            try {
                val future = ProcessCameraProvider.getInstance(ctx)
                future.addListener({
                    var provider: ProcessCameraProvider? = null
                    var owner: SimpleOwner? = null
                    var file: File? = null
                    try {
                        val p = future.get(); provider = p
                        val o = SimpleOwner(); owner = o; o.start()
                        if (p.availableCameraInfos.isEmpty()) { LogStore.add("CAM", "Kamera yo'q"); throw IllegalStateException("Kamera yo'q") }
                        val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                        if (!p.hasCamera(selector)) { throw IllegalStateException(if (front) "Old kamera yo'q" else "Orqa kamera yo'q") }
                        val f = File(ctx.cacheDir, "cap_${System.currentTimeMillis()}.jpg"); file = f
                        val outputOptions = ImageCapture.OutputFileOptions.Builder(f).build()
                        val imageCapture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                        p.unbindAll(); p.bindToLifecycle(o, selector, imageCapture)
                        imageCapture.takePicture(outputOptions, exec, object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                                val b64 = try {
                                    val bmp = BitmapFactory.decodeFile(f.absolutePath)
                                    if (bmp != null) {
                                        val bo = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.JPEG, 80, bo); bmp.recycle()
                                        Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP)
                                    } else null
                                } catch (e: Exception) { LogStore.add("CAM", "xato: ${e.message}"); null }
                                finally { f.delete() }
                                mainHandler.post { try { p.unbindAll() } catch (_: Exception) {}; try { o.stop() } catch (_: Exception) {}; busy.set(false); cb(b64) }
                            }
                            override fun onError(e: ImageCaptureException) {
                                LogStore.add("CAM", "takePicture: ${e.message}"); f.delete()
                                mainHandler.post { try { p.unbindAll() } catch (_: Exception) {}; try { o.stop() } catch (_: Exception) {}; busy.set(false); cb(null) }
                            }
                        })
                    } catch (e: Exception) {
                        LogStore.add("CAM", "umumiy: ${e.message}")
                        try { provider?.unbindAll() } catch (_: Exception) {}
                        try { owner?.stop() } catch (_: Exception) {}
                        file?.delete(); busy.set(false); cb(null)
                    }
                }, ContextCompat.getMainExecutor(ctx))
            } catch (e: Exception) { LogStore.add("CAM", "future: ${e.message}"); busy.set(false); cb(null) }
        }
    }
}
