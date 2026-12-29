package uz.phoneadmin.app

import org.json.JSONArray
import org.json.JSONObject

object AutoReplyConfig {
    private val rules = linkedMapOf<String, String>()
    @Volatile var enabled: Boolean = true
    @Volatile var defaultReply: String = "Hozir bandman, keyinroq yozaman."

    fun setRule(keyword: String, reply: String) {
        rules[keyword.lowercase()] = reply
    }

    fun clearRules() {
        rules.clear()
    }

    fun getReplyFor(pkg: String, text: String): String? {
        if (!enabled) return null
        val lower = text.lowercase()
        for ((k, v) in rules) {
            if (lower.contains(k)) return v
        }
        return defaultReply
    }

    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("enabled", enabled)
        obj.put("defaultReply", defaultReply)
        val arr = JSONArray()
        for ((k, v) in rules) {
            arr.put(JSONObject().put("keyword", k).put("reply", v))
        }
        obj.put("rules", arr)
        return obj
    }

    fun fromJson(json: JSONObject) {
        enabled = json.optBoolean("enabled", true)
        defaultReply = json.optString("defaultReply", defaultReply)
        rules.clear()
        val arr = json.optJSONArray("rules") ?: return
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val k = o.optString("keyword", "")
            val v = o.optString("reply", "")
            if (k.isNotEmpty() && v.isNotEmpty()) rules[k] = v
        }
    }
}
