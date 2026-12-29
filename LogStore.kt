package uz.phoneadmin.app

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

object LogStore {
    private val entries = CopyOnWriteArrayList<String>()
    private const val MAX = 1000

    fun add(tag: String, msg: String) {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        entries.add("[$ts][$tag] $msg")
        if (entries.size > MAX) entries.removeAt(0)
    }

    fun all(): List<String> = entries.toList()
    fun clear() = entries.clear()

    fun dump(ctx: Context): File {
        val f = File(ctx.filesDir, "phoneadmin_log.txt")
        f.writeText(entries.joinToString("\n"))
        return f
    }
}
