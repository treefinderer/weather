package io.github.treefinderer.weather

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.SuccessResult
import io.github.treefinderer.weather.data.CachedPictures
import io.github.treefinderer.weather.data.PictureStore
import io.github.treefinderer.weather.data.request
import io.github.treefinderer.weather.model.Picture
import io.github.treefinderer.weather.model.Slot
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate

/** The real store of the pictures' files, with a made-up server. */
@RunWith(AndroidJUnit4::class)
class PictureStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "pictures")
    private val jpeg = ByteArrayOutputStream().also { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    private var status = 200
    private var gate: CompletableDeferred<Unit>? = null
    private val asked = mutableListOf<String>()
    private val engine = MockEngine {
        asked += it.url.toString()
        gate?.await()
        respond(if (status == 200) jpeg else "{}".toByteArray(), HttpStatusCode.fromValue(status))
    }

    @Before
    @After
    fun empty() {
        folder.deleteRecursively()
    }

    private fun picture(token: String) = Picture(Slot.DAY, LocalDate.of(2026, 12, 28), "TrueColor", null, "1/2026-12-28/day.jpg", "https://pictures.example/day.jpg?token=$token")
    private suspend fun PictureStore.load(token: String): ImageResult = loader.execute(picture(token).request(context))
    private fun files() = folder.walkTopDown().filter { it.isFile && it.length() > 0 && it.name != "journal" }.toList()

    @Test
    fun aPictureIsKeptByItsNameAlsoAfterARestart() = runBlocking {
        val store = CachedPictures(context, engine)
        assertTrue(store.load("1") is SuccessResult)
        assertTrue("another address, the same picture", store.load("2") is SuccessResult)
        assertTrue(CachedPictures(context, engine).load("3") is SuccessResult)
        assertEquals(listOf("https://pictures.example/day.jpg?token=1"), asked)
        assertFalse("no address is written down", files().any { "token" in it.name })
        store.clear()
    }

    @Test
    fun anErrorIsNeverKept() = runBlocking {
        val store = CachedPictures(context, engine)
        for (code in listOf(400, 403, 404, 410, 500)) {
            status = code
            assertTrue("$code", store.load("$code") is ErrorResult)
        }
        status = 200
        assertTrue(store.load("new") is SuccessResult)
        assertEquals(6, asked.size)
        store.clear()
    }

    @Test
    fun clearingLeavesNothing() = runBlocking {
        val store = CachedPictures(context, engine)
        val before = store.loader
        assertTrue(store.load("1") is SuccessResult)
        assertTrue(files().isNotEmpty())
        store.clear()
        assertFalse(folder.exists())
        assertEquals(0L, before.memoryCache!!.size)

        // The next session starts without it.
        assertTrue(store.load("2") is SuccessResult)
        assertEquals(2, asked.size)
        store.clear()
    }

    @Test
    fun aPictureThatIsStillLoadingWhenTheSessionEndsIsNotKept() = runBlocking {
        val store = CachedPictures(context, engine)
        val before = store.loader
        gate = CompletableDeferred()
        val late = async { runCatching { before.execute(picture("1").request(context)) } }
        while (asked.isEmpty()) delay(10)
        store.clear()
        // The next session is already open.
        val after = store.loader
        gate!!.complete(Unit)
        late.await()
        delay(200)
        assertEquals(emptyList<File>(), files())
        assertEquals(0L, before.memoryCache!!.size + after.memoryCache!!.size)
        // The old loader has nowhere to keep anything any more.
        runCatching { before.execute(picture("2").request(context)) }
        assertEquals(emptyList<File>(), files())
        store.clear()
    }
}
