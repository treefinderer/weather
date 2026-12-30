package io.github.treefinderer.weather

import io.github.treefinderer.weather.data.SupabaseConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64

/** What a public repo and the APK may hold (criterion 4). Runs in android/app. */
class SafeContentsTest {
    private val sources = File("src/main/kotlin").walk().filter { it.extension == "kt" }.toList()
    private val keyPattern = Regex("eyJ[\\w-]+\\.eyJ[\\w-]+\\.[\\w-]+|sb_(secret|publishable)_\\w+|service_role")

    @Test
    fun `the address and key are the website's, and the key is the anon key`() {
        val website = File(System.getProperty("websiteConfig")!!).readText()
        assertTrue("\"${SupabaseConfig.URL}\"" in website && "\"${SupabaseConfig.ANON_KEY}\"" in website)
        val claims = String(Base64.getUrlDecoder().decode(SupabaseConfig.ANON_KEY.split(".")[1]))
        assertTrue("\"role\":\"anon\"" in claims)
    }

    @Test
    fun `there is no other key`() {
        val keys = File("src").walk().filter { it.isFile && it.name != "SafeContentsTest.kt" }.flatMap { keyPattern.findAll(it.readText()).map { m -> m.value } }.toSet()
        assertEquals(setOf(SupabaseConfig.ANON_KEY), keys)
    }

    @Test
    fun `only the data package knows Supabase, Ktor or the server's address`() {
        val pattern = Regex("import (io\\.github\\.jan|io\\.ktor|okhttp3|java\\.net)|supabase\\.co")
        val packages = sources.filter { pattern.containsMatchIn(it.readText()) }.map { it.parentFile!!.name }.toSet()
        assertEquals(setOf("data"), packages)
    }

    @Test
    fun `nothing is logged`() {
        val logging = Regex("\\bLog\\.[a-z]\\(|println\\(|printStackTrace")
        assertEquals(emptyList<String>(), sources.filter { logging.containsMatchIn(it.readText()) }.map { it.name })
    }
}
