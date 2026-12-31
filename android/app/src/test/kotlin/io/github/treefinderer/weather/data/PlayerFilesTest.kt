package io.github.treefinderer.weather.data

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PlayerFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `only the WebView's own folders go`() {
        val cache = folder.newFolder("cache")
        val data = folder.newFolder("data")
        listOf("WebView/Default/HTTP Cache/1", "org.chromium.android_webview/2", "pictures/3").forEach { File(cache, it).apply { parentFile!!.mkdirs(); writeText("x") } }
        listOf("app_webview/Default/Cookies", "files/kept").forEach { File(data, it).apply { parentFile!!.mkdirs(); writeText("x") } }
        PlayerFiles.delete(cache, data)
        PlayerFiles.delete(cache, data)
        assertEquals(listOf("pictures") to listOf("files"), cache.list()!!.toList() to data.list()!!.toList())
    }
}
