package io.github.treefinderer.weather.data

import android.content.Context
import android.graphics.Bitmap
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.CacheStrategy
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.serviceLoaderEnabled
import coil3.size.Size
import coil3.toBitmap
import io.github.treefinderer.weather.model.Picture
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import okio.Path.Companion.toOkioPath
import java.io.File

/** Many hundreds of pictures. Android can also empty the folder when it needs the space. */
private const val DISK_BYTES = 50L * 1024 * 1024
private const val MEMORY_SHARE = 0.1

/**
 * The pictures in the app's private cache folder. Each session has a folder of its own inside it, so what is still being
 * saved when one ends can't turn up in the next.
 */
internal class CachedPictures(private val context: Context, engine: HttpClientEngine) : PictureStore {
    private val root = File(context.cacheDir, "pictures")
    private val http = HttpClient(engine)
    private var disk: DiskCache? = null
    private var current: ImageLoader? = null

    init {
        // The WebView can't forget the player's address while it runs, so the next start does the rest.
        PlayerFiles.clear(context)
    }

    override val loader: ImageLoader
        @Synchronized get() = current ?: create().also { current = it }

    private fun create(): ImageLoader {
        // After a restart the same session goes on, and so does its folder.
        val folder = root.listFiles()?.firstOrNull { it.isDirectory } ?: File(root, System.nanoTime().toString())
        val cache = DiskCache.Builder().directory(folder.toOkioPath()).maxSizeBytes(DISK_BYTES).build()
        disk = cache
        return ImageLoader.Builder(context)
            // The app's own connection, and nothing that finds itself on the class path.
            .serviceLoaderEnabled(false)
            .components { add(KtorNetworkFetcherFactory(httpClient = { http }, cacheStrategy = { OnlyPictures })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, MEMORY_SHARE).build() }
            .diskCache(cache)
            .build()
    }

    @Synchronized
    override fun clear() {
        current?.shutdown()
        disk?.shutdown()
        current = null
        disk = null
        root.deleteRecursively()
        PlayerFiles.clear(context)
    }
}

/** Coil's own strategy also keeps some error replies. Those would then stand in for the picture under its lasting name. */
private object OnlyPictures : CacheStrategy by CacheStrategy.DEFAULT {
    override suspend fun write(
        cacheResponse: NetworkResponse?,
        networkRequest: NetworkRequest,
        networkResponse: NetworkResponse,
        options: Options,
    ): CacheStrategy.WriteResult =
        if (networkResponse.code == 200) CacheStrategy.WriteResult(networkResponse) else CacheStrategy.WriteResult.DISABLED
}

/**
 * The [picture] as it was saved, for drawing it on something. From the phone when it is there, whatever became of its address.
 * Not kept in memory, where the screens have their own smaller one. Null when it can't be had.
 */
suspend fun ImageLoader.fullSize(context: Context, picture: Picture): Bitmap? {
    val request = picture.request(context).newBuilder().size(Size.ORIGINAL).allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()
    return (execute(request) as? SuccessResult)?.image?.toBitmap()
}

/** Kept by the file's name: its address is another one every hour. */
fun Picture.request(context: Context): ImageRequest =
    ImageRequest.Builder(context).data(address).diskCacheKey(path).memoryCacheKey(path).build()
