package uz.phoneadmin.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

class PollService : Service() {

    companion object {
        private const val CH_ID = "poll_channel"
        private const val NOTIF_ID = 5

        @Volatile var isRunningFlag: Boolean = false
            private set

        fun start(ctx: Context) {
            val i = Intent(ctx, PollService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
                else ctx.startService(i)
            } catch (e: Exception) {
                LogStore.add("POLL", "start xatosi: ${e.message}")
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, PollService::class.java))
        }
    }

    private lateinit var pairing: PairingManager
    private lateinit var api: ApiClient
    private var executor: CommandExecutor? = null

    @Volatile private var running = false

    override fun onCreate() {
        super.onCreate()
        pairing = PairingManager(this)
        api = ApiClient()
        executor = CommandExecutor(ctx = this)
        LogStore.add("POLL", "PollService yaratildi")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (running) return START_STICKY
        running = true
        isRunningFlag = true
        startForegroundCompat(NOTIF_ID, notif())
        LogStore.add("POLL", "Poll boshlandi")

        Thread {
            var ensured = false
            while (running) {
                try {
                    var token = pairing.token
                    if (token.isNullOrEmpty()) {
                        if (!ensured) {
                            ensured = true
                            ensurePairing { tok ->
                                if (!tok.isNullOrEmpty()) {
                                    LogStore.add("POLL", "Avto pair muvaffaqiyatli: $tok")
                                }
                            }
                        }
                        sleepQuiet(3000)
                        continue
                    }
                    if (!pairing.isPaired) {
                        ensurePairing {}
                    }

                    val resp = api.pollSync(token)
                    if (resp == null) {
                        sleepQuiet(3000)
                        continue
                    }

                    val cmd = resp.optString("command", "").trim()
                    val args = resp.optJSONObject("args")
                    val chatId = if (resp.has("chatId") && !resp.isNull("chatId")) {
                        resp.optLong("chatId")
                    } else {
                        null
                    }

                    if (cmd.isNotEmpty()) {
                        LogStore.add("CMD", "Qabul: $cmd")
                        executor!!.execute(cmd, args) { result, mime ->
                            val isMedia = mime != null && (mime.startsWith("image/") || mime.startsWith("audio/") || mime == "text/plain")
                            val payload = if (isMedia) "DATA:$mime:$result" else result
                            api.reportSync(token, payload, chatId, mime, cmd)
                        }
                        sleepQuiet(400)
                    } else {
                        sleepQuiet(2500)
                    }
                } catch (e: Exception) {
                    LogStore.add("POLL", "Xato: ${e.message}")
                    sleepQuiet(3000)
                }
            }
        }.start()

        return START_STICKY
    }

    private fun ensurePairing(cb: (String?) -> Unit) {
        try {
            val devId = pairing.deviceId ?: android.provider.Settings.Secure.getString(
                contentResolver, android.provider.Settings.Secure.ANDROID_ID
            )
            api.pair(Build.MODEL, Build.VERSION.RELEASE, devId) { json ->
                if (json != null) {
                    val id = json.optString("deviceId")
                    val tok = json.optString("token")
                    if (id.isNotEmpty() && tok.isNotEmpty()) {
                        pairing.deviceId = id
                        pairing.token = tok
                        cb(tok)
                        return@pair
                    }
                }
                cb(null)
            }
        } catch (e: Exception) {
            LogStore.add("POLL", "ensurePairing xato: ${e.message}")
            cb(null)
        }
    }

    private fun sleepQuiet(ms: Long) {
        try { Thread.sleep(ms) } catch (_: InterruptedException) {}
    }

    override fun onDestroy() {
        running = false
        isRunningFlag = false
        try { api.cancelPoll() } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        PollService.start(applicationContext)
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(id, notification)
        }
    }

    private fun notif(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val c = NotificationChannel(CH_ID, "Poll", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(c)
        }
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CH_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return b.setContentTitle("PhoneAdmin faol")
            .setContentText("Buyruqlar kutilmoqda...")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .build()
    }
}
