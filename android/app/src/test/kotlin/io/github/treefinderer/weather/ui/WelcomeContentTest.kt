package io.github.treefinderer.weather.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/** Welcome says and shows what `screen-landing` in the website's index.html does. */
class WelcomeContentTest {
    private val page = File(System.getProperty("websitePage")!!).readText().substringAfter("id=\"screen-landing\"").substringBefore("id=\"screen-loading\"")
    private val sections = page.split("<section ")

    private fun String.all(pattern: String) = Regex(pattern, RegexOption.DOT_MATCHES_ALL).findAll(this).map { it.groupValues[1] }.toList()
    private fun String.plain() = replace(Regex("<[^>]+>"), "")

    @Test
    fun `the hero, steps and closing`() {
        val hero = sections.first()
        assertEquals(listOf(WelcomeContent.TITLE), hero.all("<h2[^>]*>(.*?)</h2>"))
        assertEquals(listOf(WelcomeContent.TEXT), hero.all("<p class=\"hero-sub\">(.*?)</p>"))
        assertEquals(listOf(WelcomeContent.HERO.alt), hero.all(" alt=\"(.*?)\""))
        val steps = sections.single { "steps-title\">" in it }
        assertEquals(listOf(WelcomeContent.STEPS_TITLE), steps.all("<h3[^>]*>(.*?)</h3>"))
        assertEquals(WelcomeContent.STEPS, steps.all("<h4>(.*?)</h4>").zip(steps.all("<p>(.*?)</p>"), ::Step))
        val closing = sections.single { "closing-title\">" in it }
        assertEquals(listOf(WelcomeContent.CLOSING_TITLE), closing.all("<h3[^>]*>(.*?)</h3>"))
        assertEquals(listOf(WelcomeContent.CLOSING_TEXT), closing.all("<p class=\"closing-sub\">(.*?)</p>"))
    }

    @Test
    fun `every feature in the website's order`() {
        val features = sections.filter { "feature-text" in it }
        assertEquals(6, features.size)
        assertEquals(features.size, WelcomeContent.FEATURES.size)
        features.zip(WelcomeContent.FEATURES).forEach { (web, app) ->
            assertEquals(listOf(app.eyebrow), web.all("<p class=\"eyebrow\">(.*?)</p>"))
            assertEquals(listOf(app.title), web.all("<h3[^>]*>(.*?)</h3>"))
            assertEquals(listOf(app.text), web.all("<p>(.*?)</p>"))
            assertEquals(app.shot?.alt.orEmpty(), web.all(" alt=\"(.*?)\"").single())
            assertEquals(app.shot?.file, web.all("assets/shots/([\\w-]+-1280\\.jpg)").firstOrNull())
            val credit = web.all("<p class=\"feature-credit\">(.*?)</p>").singleOrNull()
            assertEquals(credit?.plain().orEmpty(), app.credit.joinToString("") { if (it is Link) it.text else it.toString() })
            assertEquals(credit?.all("href=\"(.*?)\"").orEmpty(), app.credit.filterIsInstance<Link>().map { it.address })
        }
    }

    @Test
    fun `what the app doesn't have yet says so`() {
        val badged = WelcomeContent.FEATURES.filter { it.badge != null }
        assertEquals(listOf("Your cities", "From above", "Live view", "Email"), badged.map { it.eyebrow })
        assertEquals(setOf("On the website for now"), badged.map { it.badge }.toSet())
    }

    @Test
    fun `the webcam drawing is a copy of the website's as it is now`() {
        val hash = MessageDigest.getInstance("SHA-256").digest(File(System.getProperty("websiteWebcam")!!).readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals(
            "assets/feature-webcam.svg changed. Bring res/drawable/feature_webcam.xml in step with it, then put the new hash here.",
            "f3656b43ad0d89c69302768f5f8012a80eebafa301ce61814a8c6b627cdce95c", hash,
        )
    }
}
