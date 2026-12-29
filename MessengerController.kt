package uz.phoneadmin.app

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections

object MessengerController {

    val SUPPORTED_PACKAGES = setOf(
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.telegram.plus",
        "com.instagram.android",
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.viber.voip",
        "com.facebook.orca",
        "org.thoughtcrime.securesms",
        "com.snapchat.android",
        "com.zhiliaoapp.musically",
        "com.facebook.katana",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.mms"
    )

    @Volatile private var service: AccessibilityService? = null

    private val lastButtons = Collections.synchronizedList(mutableListOf<JSONObject>())
    private val lastEdits = Collections.synchronizedList(mutableListOf<AccessibilityNodeInfo>())

    fun attach(svc: AccessibilityService) { service = svc }
    fun detach() { service = null; lastButtons.clear(); lastEdits.clear() }
    fun isReady(): Boolean = service != null

    // JSON emas, oddiy ro'yxat qaytaradi: "0. Telegram\n1. Instagram..."
    fun dumpScreenText(): String {
        val svc = service ?: return "Accessibility xizmati ulanmagan"
        val root = svc.rootInActiveWindow ?: return "Faol oyna yo'q"
        val sb = StringBuilder()
        collectTexts(root, sb, 0)
        return sb.toString().trim().ifEmpty { "Ekranda matn yo'q" }
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, sb: StringBuilder, depth: Int) {
        node ?: return
        if (depth > 60) return
        val text = node.text?.toString()
        val desc = node.contentDescription?.toString()
        if (!text.isNullOrEmpty()) sb.append(text).append("\n")
        else if (!desc.isNullOrEmpty()) sb.append(desc).append("\n")
        for (i in 0 until node.childCount) collectTexts(node.getChild(i), sb, depth + 1)
    }

    // Ekrandagi bosiladigan tugmalarni indekslab saqlaydi va "0. Nomi" formatida qaytaradi
    fun scanButtons(): String {
        val svc = service ?: return "Accessibility xizmati yo'q"
        val root = svc.rootInActiveWindow ?: return "Faol oyna yo'q"
        val out = mutableListOf<JSONObject>()
        val edits = mutableListOf<AccessibilityNodeInfo>()
        collectButtons(root, out, edits, 0)
        synchronized(lastButtons) {
            lastButtons.clear()
            lastButtons.addAll(out)
        }
        synchronized(lastEdits) {
            lastEdits.clear()
            lastEdits.addAll(edits)
        }
        if (out.isEmpty()) return "Ekranda tugma topilmadi"
        val sb = StringBuilder("Ekrandagi tugmalar:\n")
        out.forEachIndexed { idx, obj ->
            val label = obj.optString("text").ifEmpty { obj.optString("desc") }
            sb.append("$idx. ").append(label.take(40)).append("\n")
        }
        sb.append("Matn maydonlari: ${edits.size}")
        return sb.toString()
    }

    private fun collectButtons(
        node: AccessibilityNodeInfo?,
        out: MutableList<JSONObject>,
        edits: MutableList<AccessibilityNodeInfo>,
        depth: Int
    ) {
        node ?: return
        if (depth > 60) return
        val cls = node.className?.toString()?.substringAfterLast('.') ?: ""
        if (cls.contains("EditText") && node.isEditable) {
            edits.add(node)
        }
        if (node.isClickable) {
            val t = node.text?.toString() ?: ""
            val d = node.contentDescription?.toString() ?: ""
            if (t.isNotEmpty() || d.isNotEmpty()) {
                out.add(JSONObject().put("text", t).put("desc", d).put("cls", cls))
            }
        }
        for (i in 0 until node.childCount) collectButtons(node.getChild(i), out, edits, depth + 1)
    }

    // Indeks bo'yicha saqlangan tugmani bosadi
    fun clickByIndex(index: Int): String {
        val list = synchronized(lastButtons) { lastButtons.toList() }
        if (index < 0 || index >= list.size) return "Tugma topilmadi: $index"
        val svc = service ?: return "Accessibility xizmati yo'q"
        val root = svc.rootInActiveWindow ?: return "Faol oyna yo'q"
        val obj = list[index]
        val label = obj.optString("text").ifEmpty { obj.optString("desc") }
        val key = obj.optString("text").ifEmpty { obj.optString("desc") }
        val found = root.findAccessibilityNodeInfosByText(key)
        if (found.isNullOrEmpty()) {
            scanButtons()
            return "Tugma endi ekranda yo'q, ro'yxat yangilandi"
        }
        for (n in found) {
            var cur: AccessibilityNodeInfo? = n
            while (cur != null) {
                if (cur.isClickable) {
                    cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    return "Bosildi: $label"
                }
                cur = cur.parent
            }
        }
        return "Bosib bo'lmadi: $label"
    }

    fun clickByText(text: String): Boolean {
        val svc = service ?: return false
        val root = svc.rootInActiveWindow ?: return false
        val nodes = root.findAccessibilityNodeInfosByText(text) ?: return false
        if (nodes.isEmpty()) return false
        for (n in nodes) {
            var cur: AccessibilityNodeInfo? = n
            while (cur != null) {
                if (cur.isClickable) {
                    cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    return true
                }
                cur = cur.parent
            }
        }
        return false
    }

    // Joriy ekrandagi matn maydoniga yozadi (chat qidirish yoki xabar yozish)
    fun setTextOnField(fieldIndex: Int, text: String): String {
        val edits = synchronized(lastEdits) { lastEdits.toList() }
        val target = if (fieldIndex in edits.indices) edits[fieldIndex] else edits.firstOrNull()
            ?: findEditText(service?.rootInActiveWindow)
            ?: return "Matn maydoni topilmadi"
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return "Yozildi: $text"
    }

    // Chatni ochish: qidiruvga yozadi, birinchi natijani bosadi
    fun openChatByName(name: String): String {
        val svc = service ?: return "Accessibility xizmati yo'q"
        val root = svc.rootInActiveWindow ?: return "Faol oyna yo'q"
        val searchNodes = root.findAccessibilityNodeInfosByText("Search")
            ?: root.findAccessibilityNodeInfosByText("Qidirish")
        if (!searchNodes.isNullOrEmpty()) {
            for (n in searchNodes) {
                var cur: AccessibilityNodeInfo? = n
                while (cur != null) {
                    if (cur.isClickable) { cur.performAction(AccessibilityNodeInfo.ACTION_CLICK); break }
                    cur = cur.parent
                }
            }
        }
        Thread.sleep(800)
        val edit = findEditText(svc.rootInActiveWindow)
        if (edit != null) {
            val args = Bundle()
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, name)
            edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            Thread.sleep(1000)
            val results = svc.rootInActiveWindow?.findAccessibilityNodeInfosByText(name)
            if (!results.isNullOrEmpty()) {
                for (n in results) {
                    var cur: AccessibilityNodeInfo? = n
                    while (cur != null) {
                        if (cur.isClickable) { cur.performAction(AccessibilityNodeInfo.ACTION_CLICK); return "Chat ochildi: $name" }
                        cur = cur.parent
                    }
                }
            }
        }
        return "Chat topilmadi: $name"
    }

    fun sendMessage(text: String): String {
        val svc = service ?: return "Accessibility xizmati yo'q"
        val root = svc.rootInActiveWindow ?: return "Faol oyna yo'q"
        val edit = findEditText(root) ?: return "Xabar maydoni topilmadi"
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        Thread.sleep(300)
        val send = root.findAccessibilityNodeInfosByText("Send")
            ?: root.findAccessibilityNodeInfosByText("Yuborish")
        if (!send.isNullOrEmpty()) {
            for (n in send) {
                var cur: AccessibilityNodeInfo? = n
                while (cur != null) {
                    if (cur.isClickable) { cur.performAction(AccessibilityNodeInfo.ACTION_CLICK); return "Xabar yuborildi" }
                    cur = cur.parent
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            edit.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        } else {
            @Suppress("DEPRECATION")
            edit.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        return "Xabar yuborildi (IME)"
    }

    private fun findEditText(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        root ?: return null
        if (root.className?.toString()?.contains("EditText") == true && root.isEditable) return root
        for (i in 0 until root.childCount) {
            val found = findEditText(root.getChild(i))
            if (found != null) return found
        }
        return null
    }

    fun listChats(): String {
        val svc = service ?: return "Accessibility xizmati yo'q"
        val root = svc.rootInActiveWindow ?: return "Faol oyna yo'q"
        val sb = StringBuilder()
        collectTexts(root, sb, 0)
        return sb.toString().trim().ifEmpty { "Chatlar yo'q" }
    }

    fun autoReplyNotification(pkg: String, title: String, text: String): String {
        val reply = AutoReplyConfig.getReplyFor(pkg, text)
        if (reply.isNullOrEmpty()) return "Avto javob o'chirilgan"
        return sendMessage(reply)
    }
}
