package io.github.treefinderer.weather

import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.treefinderer.weather.calc.NONE
import io.github.treefinderer.weather.calc.PictureText
import io.github.treefinderer.weather.calc.PostcardColors
import io.github.treefinderer.weather.calc.PostcardRow
import io.github.treefinderer.weather.calc.PostcardWords
import io.github.treefinderer.weather.data.PhonePostcardFiles
import io.github.treefinderer.weather.ui.PostcardArtist
import io.github.treefinderer.weather.ui.cut
import io.github.treefinderer.weather.ui.wrap
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The real files of saved and shared postcards, against a made-up file manager, and the card itself (spec 0031). */
@RunWith(AndroidJUnit4::class)
class PostcardFilesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = PhonePostcardFiles(context)
    private val root = File(context.cacheDir, "postcards")
    private val other = OtherAppOnThePhone(context.contentResolver)
    private fun shared() = root.walkTopDown().filter { it.isFile }.toList()

    @Before
    @After
    fun empty() = files.clear()

    @Test
    fun aDocumentIsFilledAndAnOlderLongerOneIsReplaced() = runBlocking {
        val document = other.create("new.png")
        assertTrue(files.save(document) { it.write(ByteArray(5000)); true })
        assertTrue(files.save(document) { it.write(byteArrayOf(1, 2, 3)); true })
        assertArrayEquals(byteArrayOf(1, 2, 3), other.bytes(document))
    }

    @Test
    fun aFailedSaveLeavesNoFile() = runBlocking {
        for (name in listOf("full.png", "locked.png")) {
            assertFalse(name, files.save(other.create(name)) { it.write(ByteArray(100_000)); true })
            assertFalse(name, other.exists(name))
        }
        for (write in listOf<() -> Boolean>({ false }, { throw IOException("Made up") }, { error("Made up") })) {
            assertFalse(files.save(other.create("a.png")) { it.write(1); write() })
            assertFalse(other.exists("a.png"))
        }
    }

    /** The user can pick a file that was there before. Nothing was written over it yet. */
    @Test
    fun aFileFromBeforeStaysWhenNothingWasWritten() = runBlocking {
        val document = other.create("locked-before.png", byteArrayOf(7))
        assertFalse(files.save(document) { true })
        files.discard(document)
        assertTrue(other.exists("locked-before.png"))
        files.discard(other.create("empty.png"))
        assertFalse(other.exists("empty.png"))
    }

    /** Drawing comes first. Only a file that can't take the finished picture loses what was in it, and it is still the user's. */
    @Test
    fun aFileFromBeforeOutlivesAFailedSave() = runBlocking {
        val before = byteArrayOf(7, 8, 9)
        for (write in listOf<() -> Boolean>({ false }, { throw IOException("Made up") }, { throw OutOfMemoryError("Made up") })) {
            val document = other.create("before.png", before)
            assertFalse(files.save(document) { it.write(1); write() })
            assertArrayEquals(before, other.bytes(document))
        }
        // Stopped while drawing, or just as it is done.
        for (rest in listOf<suspend () -> Boolean>({ awaitCancellation() }, { runCatching { awaitCancellation() }; true })) {
            val begun = CompletableDeferred<Unit>()
            val document = other.create("before.png", before)
            val saving = launch(Dispatchers.Default) { files.save(document) { it.write(1); begun.complete(Unit); rest() } }
            begun.await()
            saving.cancelAndJoin()
            assertArrayEquals(before, other.bytes(document))
        }

        assertFalse(files.save(other.create("full-before.png", before)) { it.write(ByteArray(100_000)); true })
        assertTrue(other.exists("full-before.png"))
    }

    @Test
    fun aSaveThatIsStoppedLeavesNoFile() = runBlocking {
        val begun = CompletableDeferred<Unit>()
        val document = other.create("stopped.png")
        val saving = launch(Dispatchers.Default) {
            files.save(document) {
                it.write(1)
                begun.complete(Unit)
                // As drawing the bytes does: it can't be stopped, only refused.
                while (true) it.write(ByteArray(100))
                @Suppress("UNREACHABLE_CODE") true
            }
        }
        begun.await()
        saving.cancelAndJoin()
        assertFalse(other.exists("stopped.png"))
    }

    @Test
    fun eachShareTakesThePlaceOfTheOneBefore() = runBlocking {
        val first = files.share("postcard-東京-2026-12-28.png") { it.write(1); true }!!
        assertEquals(1, shared().size)
        val second = files.share("postcard-東京-2026-12-28.png") { it.write(byteArrayOf(1, 2)); true }!!
        assertNotEquals("nobody can guess the next address", first, second)
        assertEquals(listOf(2L), shared().map { it.length() })
        assertEquals("postcard-東京-2026-12-28.png", shared().single().name)
        assertEquals(1, root.listFiles()!!.size)
        files.clear()
        assertFalse(root.exists())
    }

    @Test
    fun aShareThatFailsOrIsStoppedLeavesNothing() = runBlocking {
        assertNull(files.share("a.png") { it.write(1); false })
        assertNull(files.share("a.png") { throw IOException("Made up") })
        assertEquals(emptyList<File>(), shared())

        // The session ends while the file is being made.
        val begun = CompletableDeferred<Unit>()
        val ended = CompletableDeferred<Unit>()
        val late = async(Dispatchers.Default) {
            files.share("a.png") {
                it.write(1)
                begun.complete(Unit)
                ended.await()
                it.write(1)
                true
            }
        }
        begun.await()
        files.clear()
        ended.complete(Unit)
        assertNull(late.await())
        assertFalse(root.exists())

        // Only the user leaves the screen.
        val again = CompletableDeferred<Unit>()
        val left = launch(Dispatchers.Default) { files.share("a.png") { it.write(1); again.complete(Unit); while (true) it.write(1); @Suppress("UNREACHABLE_CODE") true } }
        again.await()
        left.cancelAndJoin()
        assertEquals(emptyList<File>(), shared())
    }

    /** With a user of its own, so Android decides what it may read. */
    @Test
    fun onlyTheAppThatGotAPostcardCanReadIt() = runBlocking {
        val address = files.share("a.png") { it.write(ByteArray(300)); true }!!
        assertEquals("without a share", -1, other.read(address))
        val provider = context.packageManager.resolveContentProvider("${context.packageName}.postcards", 0)!!
        assertFalse(provider.exported)

        File(context.cacheDir, "pictures-test").writeText("private")
        for (path in listOf("../pictures-test", "..%2Fpictures-test", "../../files", "")) {
            assertThrows(path, Exception::class.java) { context.contentResolver.openInputStream(Uri.parse("content://${context.packageName}.postcards/postcards/$path"))!!.close() }
        }
        assertThrows(IllegalArgumentException::class.java) { FileProvider.getUriForFile(context, "${context.packageName}.postcards", File(context.cacheDir, "pictures-test")) }
        File(context.cacheDir, "pictures-test").delete()
        Unit
    }

    // --- The card ---

    private val normal = listOf("14°C", "Partly cloudy", "Wind 12 km/h")
    private fun words(place: String = "Oslo, Oslo, Norway", line: String = "", values: List<String>? = normal, credits: List<String> = listOf("Weather: Open-Meteo and MET Norway", PictureText.CREDIT)) =
        PostcardWords(place, "Wednesday, Dec 3, 2025", listOf(PostcardRow("Day (12pm)", values), PostcardRow("Night (12am)", null)), line, credits)

    private fun draw(words: PostcardWords, picture: Bitmap? = null, colors: PostcardColors = PostcardColors.LIGHT): Bitmap =
        PostcardArtist(context).run { blank().also { draw(it, words, picture, null, colors) } }

    /** Whether anything but paper is in this part of the card. */
    private fun Bitmap.hasInk(x: IntRange, y: IntRange): Boolean = y.any { row -> x.any { getPixel(it, row) != getPixel(5, 5) } }

    @Test
    fun theCardHasItsSizeAndColours() {
        val light = draw(words())
        assertEquals(1200 to 1600, light.width to light.height)
        assertEquals(0xFFFBF8F1.toInt(), light.getPixel(5, 5))
        assertEquals(0xFF1E1D1B.toInt(), draw(words(), colors = PostcardColors.DARK).getPixel(5, 5))
        val picture = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF336699.toInt()) }
        assertEquals(0xFF336699.toInt(), draw(words(), picture).getPixel(600, 600))
        assertEquals("the corner is round", 0xFFFBF8F1.toInt(), draw(words(), picture).getPixel(57, 57))
    }

    /** Whatever the texts: nothing in the margins, and no text over another's lines. */
    @Test
    fun longTextsStayInTheirPlaces() {
        val long = "Llanfairpwllgwyngyllgogerychwyrndrobwllllantysiliogogoch, Isle of Anglesey, United Kingdom"
        for (line in listOf("x".repeat(80), "Wide words WWWWWWWWWW ".repeat(4).take(80), "🌊".repeat(40), "עברית ".repeat(13), "")) {
            val card = draw(words(long, line, listOf("-25°C", "Thunderstorm", "Wind 260 km/h")))
            for (x in listOf(0..53, 1147..1199)) assertFalse("$line: margin", card.hasInk(x, 1160..1599))
            for (y in listOf(1150..1172, 1484..1509, 1515..1530, 1570..1599)) assertFalse("$line: $y", card.hasInk(56..1143, y))
            assertEquals(line, line.isNotEmpty(), card.hasInk(56..1143, 1392..1475))
        }
    }

    @Test
    fun textIsCutAndWrappedAsOnTheWebsite() {
        val width: (String) -> Float = { it.codePointCount(0, it.length).toFloat() }
        fun wrapped(text: String, room: Float) = wrap(text, room, width) { rest, most -> cut(rest, most, width) }
        assertEquals("abc", cut("abc", 3f, width))
        assertEquals("ab…", cut("abcd", 3f, width))
        assertEquals("no space before the dots", "a…", cut("a bcd", 3f, width))
        assertEquals("🌊🌊…", cut("🌊🌊🌊🌊", 3f, width))
        assertEquals(listOf("one two"), wrapped("one two", 7f))
        assertEquals(listOf("one", "two"), wrapped("one  two", 6f))
        assertEquals(listOf("🌊🌊🌊", "🌊"), wrapped("🌊🌊🌊🌊", 3f))
        assertEquals(listOf("one", "two…"), wrapped("one two three", 5f))
        assertEquals(NONE, wrapped(NONE, 5f).single())
    }
}
