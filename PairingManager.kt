package uz.phoneadmin.app

import android.content.Context
import android.content.SharedPreferences

class PairingManager(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("pa", Context.MODE_PRIVATE)

    var deviceId: String?
        get() = p.getString("id", null)
        set(v) = p.edit().putString("id", v).apply()

    var token: String?
        get() = p.getString("tok", null)
        set(v) = p.edit().putString("tok", v).apply()

    val isPaired: Boolean
        get() = !deviceId.isNullOrEmpty() && !token.isNullOrEmpty()
}
