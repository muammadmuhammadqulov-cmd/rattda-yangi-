package uz.phoneadmin.app

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject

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

    @Volatile
    private var service: AccessibilityService? = null

    fun attach(svc: AccessibilityService) {
        service = svc
    }

    fun detach() {
        service = null
    }

    fun isReady(): Boolean = service != null

    fun dumpScreenText(): String {
        val svc = service ?: return "Accessibility xizmati ulanmagan"
        val root = svc.rootInActiveWindow ?: return "Faol oyna yo'q"
        val sb = StringBuilder()
        collectTexts(root, sb, 0)
        return sb.toString().ifEmpty { "Ekranda matn yo'q" }
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, sb: StringBuilder, depth: Int) {
        node ?: return
        if (depth > 60) return
        val text = node.text?.toString()
        val desc = node.contentDescription?.toString()
        if (!text.isNullOrEmpty()) sb.append(text).append("\n")
        if (!desc.isNullOrEmpty() && desc != text) sb.append("[desc] ").append(desc).append("\n")
        for (i in 0 until node.childCount) {
            collectTexts(node.getChild(i), sb, depth + 1)
        }
    }

    fun dumpButtons(): List<JSONObject> {
        val svc = service ?: return emptyList()
        val root = svc.rootInActiveWindow ?: return emptyList()
        val out = mutableListOf<JSONObject>()
        collectButtons(root, out, 0)
        return out
    }

    private fun collectButtons(node: AccessibilityNodeInfo?, out: MutableList<JSONObject>, depth: Int) {
        node ?: return
        if (depth > 60) return
        if (node.isClickable && (node.text != null || node.contentDescription != null)) {
            out.add(
                JSONObject()
                    .put("text", node.text?.toString() ?: "")
                    .put("desc", node.contentDescription?.toString() ?: "")
                    .put("cls", node.className?.toString()?.substringAfterLast('.') ?: "")
            )
        }
        for (i in 0 until node.childCount) {
            collectButtons(node.getChild(i), out, depth + 1)
        }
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

    fun openChatByName(name: String): String {
        val svc = service ?: return "Accessibility xizmati yo'q"
        val root = svc.rootInActiveWindow ?: return "Faol oyna yo'q"
        val searchNodes = root.findAccessibilityNodeInfosByText("Search")
            ?: root.findAccessibilityNodeInfosByText("Qidirish")
        if (!searchNodes.isNullOrEmpty()) {
            for (n in searchNodes) {
                var cur: AccessibilityNodeInfo? = n
                while (cur != null) {
                    if (cur.isClickable) {
                        cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        break
                    }
                    cur = cur.parent
                }
            }
        }
        Thread.sleep(800)
        val edit = findEditText(svc.rootInActiveWindow)
        if (edit != null) {
            val args = Bundle()
            args.putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                name
            )
            edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            Thread.sleep(1000)
            val results = svc.rootInActiveWindow?.findAccessibilityNodeInfosByText(name)
            if (!results.isNullOrEmpty()) {
                for (n in results) {
                    var cur: AccessibilityNodeInfo? = n
                    while (cur != null) {
                        if (cur.isClickable) {
                            cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            return "Chat ochildi: $name"
                        }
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
        args.putCharSequence(
            AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
            text
        )
        edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        Thread.sleep(300)
        val send = root.findAccessibilityNodeInfosByText("Send")
            ?: root.findAccessibilityNodeInfosByText("Yuborish")
        if (!send.isNullOrEmpty()) {
            for (n in send) {
                var cur: AccessibilityNodeInfo? = n
                while (cur != null) {
                    if (cur.isClickable) {
                        cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        return "Xabar yuborildi"
                    }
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
        if (root.className?.toString()?.contains("EditText") == true && root.isEditable) {
            return root
        }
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
        return sb.toString().ifEmpty { "Chatlar yo'q" }
    }

    fun autoReplyNotification(pkg: String, title: String, text: String): String {
        val reply = AutoReplyConfig.getReplyFor(pkg, text)
        if (reply.isNullOrEmpty()) return "Avto javob o'chirilgan"
        return sendMessage(reply)
    }
}
