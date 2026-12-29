package uz.phoneadmin.app

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.Collections

class NotificationListener : NotificationListenerService() {

    companion object {
        private val recent: MutableList<String> = Collections.synchronizedList(mutableListOf())
        fun snapshot(): List<String> = synchronized(recent) { recent.toList() }
        private val MESSENGER_PKGS = MessengerController.SUPPORTED_PACKAGES
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        val e = sbn.notification.extras
        val title = e.getString("android.title") ?: ""
        val text = e.getString("android.text") ?: ""
        val line = "• [$title] $text"
        synchronized(recent) {
            recent.add(0, line)
            if (recent.size > 100) recent.removeAt(recent.size - 1)
        }
        if (AutoReplyConfig.enabled && pkg in MESSENGER_PKGS && title.isNotEmpty()) {
            try {
                val reply = AutoReplyConfig.getReplyFor(pkg, text)
                if (!reply.isNullOrEmpty() && MessengerController.isReady()) {
                    MessengerController.sendMessage(reply)
                    LogStore.add("AUTOREPLY", "$pkg -> $reply")
                }
            } catch (e: Exception) {
                LogStore.add("AUTOREPLY", "Xato: ${e.message}")
            }
        }
    }
}
