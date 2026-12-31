package io.github.treefinderer.weather.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import java.io.File

/**
 * What Windy's player leaves behind in the WebView's own files. They end with the pictures. Only for the main thread,
 * except [clear].
 */
object PlayerFiles {
    /** Whether this process has a WebView. Then only the WebView may touch its files. */
    private var isUsed = false
    private var open = 0
    private var isDue = false

    /** A WebView was made. */
    fun used() { isUsed = true }

    fun opened() { open++ }

    /** After the player's WebView was destroyed. */
    fun closed(context: Context) {
        open--
        clearIfDue(context.applicationContext)
    }

    /** An open player is closed first, by its own screen. It would go on saving files. */
    fun clear(context: Context) {
        val app = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) return Unit.also { Handler(Looper.getMainLooper()).post { clear(app) } }
        isDue = true
        clearIfDue(app)
    }

    private fun clearIfDue(context: Context) {
        if (!isDue || open > 0) return
        isDue = false
        // Without one in this process, none is made: starting it takes long, and a phone can have none.
        if (!isUsed) return delete(context.cacheDir, context.dataDir)
        // It can be missing in the middle of an update.
        runCatching {
            WebView(context).run {
                clearCache(true)
                destroy()
            }
            CookieManager.getInstance().run {
                removeAllCookies(null)
                flush()
            }
            WebStorage.getInstance().deleteAllData()
        }
    }

    internal fun delete(cache: File, data: File) =
        listOf(File(cache, "WebView"), File(cache, "org.chromium.android_webview"), File(data, "app_webview")).forEach { it.deleteRecursively() }
}
