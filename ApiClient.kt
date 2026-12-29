package uz.phoneadmin.app

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class ApiClient {
    companion object {
        const val BASE_URL = "https://phoneadmin2.onrender.com"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun pair(model: String, androidVersion: String, deviceId: String?, cb: (JSONObject?) -> Unit) {
        val payload = JSONObject().put("model", model).put("android", androidVersion).put("deviceId", deviceId ?: "")
        post("$BASE_URL/api/pair", payload, cb)
    }

    fun pollSync(token: String): JSONObject? {
        val req = Request.Builder().url("$BASE_URL/api/poll").header("Authorization", "Bearer $token").get().build()
        return executeSync(req)
    }

    fun poll(token: String, cb: (JSONObject?) -> Unit) { Thread { cb(pollSync(token)) }.start() }

    fun report(token: String, result: String, cb: (JSONObject?) -> Unit = {}) {
        val payload = JSONObject().put("token", token).put("result", result)
        post("$BASE_URL/api/report", payload, cb)
    }

    fun reportSync(token: String, result: String, chatId: Long? = null, mime: String? = null, command: String? = null) {
        val payload = JSONObject().put("token", token).put("result", result)
        if (chatId != null) payload.put("chatId", chatId)
        if (mime != null) payload.put("mime", mime)
        if (command != null) payload.put("command", command)
        val req = Request.Builder().url("$BASE_URL/api/report").post(payload.toString().toRequestBody(jsonMedia)).build()
        Thread { executeSync(req) }.start()
    }

    fun cancelPoll() { client.dispatcher.cancelAll() }

    private fun post(url: String, payload: JSONObject, cb: (JSONObject?) -> Unit) {
        val req = Request.Builder().url(url).post(payload.toString().toRequestBody(jsonMedia)).build()
        Thread { cb(executeSync(req)) }.start()
    }

    private fun executeSync(req: Request): JSONObject? {
        repeat(3) { attempt ->
            try {
                client.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && text.isNotBlank()) return JSONObject(text)
                }
            } catch (_: Exception) {}
            if (attempt < 2) { try { Thread.sleep(3000L) } catch (_: Exception) {} }
        }
        return null
    }
}
