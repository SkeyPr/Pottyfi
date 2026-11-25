package com.pottyfi.app

import android.app.Application
import android.util.Log
import com.pottyfi.shared.Secrets
import com.pottyfi.shared.subsonic.SharedLog
import androidx.core.net.toUri
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.intercept.Interceptor
import coil.key.Keyer
import coil.request.ImageResult
import coil.request.Options
import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.app.ui.theme.AppTheme
import java.io.File

class PottyFiApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        // The Groq, Last.fm and Pi clients live in :shared now and read their keys
        // from Secrets rather than from this module's generated BuildConfig, which is
        // what used to tie them to Android. Set before anything can ask.
        Secrets.groqApiKey = BuildConfig.GROQ_API_KEY
        Secrets.lastFmApiKey = BuildConfig.LASTFM_API_KEY
        Secrets.pottyFiApiToken = BuildConfig.POTTYFI_API_TOKEN
        // The shared module logs through a sink rather than depending on Android;
        // point it at Logcat so moving SubsonicClient out did not lose its logging.
        SharedLog.sink = { level, tag, message ->
            when (level) {
                SharedLog.Level.DEBUG -> Log.d(tag, message)
                SharedLog.Level.INFO -> Log.i(tag, message)
                SharedLog.Level.WARN -> Log.w(tag, message)
            }
        }
        ServiceLocator.init(this)
        // After the locator, because the palette is read out of a store it owns.
        AppTheme.init()
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(CoverArtKeyer())
            add(CoverArtDiskKeyInterceptor())
        }
        .diskCache {
            DiskCache.Builder()
                .directory(File(cacheDir, "coil-artwork"))
                .maxSizeBytes(256L * 1024 * 1024)
                .build()
        }
        .respectCacheHeaders(false)
        .build()
}

/**
 * The stable identity of a cover-art request, ignoring the parts that change per call.
 *
 * A cover URL carries a one-time auth salt and the host that happened to answer (LAN at
 * home, Tailscale away), so the URL itself says nothing about which image it is. The
 * cover-art id and the requested size do.
 */
internal fun stableCoverKey(data: Any?): String? {
    val url = data as? String ?: return null
    if (!url.contains("/rest/getCoverArt")) return null
    val uri = url.toUri()
    val id = uri.getQueryParameter("id") ?: return null
    val size = uri.getQueryParameter("size").orEmpty()
    return "coverArt-$id-$size"
}

/** Keys the in-memory cache, which is what keeps scrolling smooth within a session. */
private class CoverArtKeyer : Keyer<String> {
    override fun key(data: String, options: Options): String? = stableCoverKey(data)
}

/**
 * Keys the *disk* cache, which is what makes artwork survive a restart.
 *
 * A Keyer only sets the memory-cache key; Coil's disk cache falls back to the request
 * data, i.e. the full salted URL. So every load missed on disk, re-downloaded, and wrote
 * a fresh entry under a key nothing would ever ask for again — the cache had grown past
 * 31,000 entries for a library of a few hundred covers, thrashing against its own size
 * limit while every cold start began empty. Setting the key here is what actually makes
 * the cache a cache.
 */
private class CoverArtDiskKeyInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val key = stableCoverKey(chain.request.data) ?: return chain.proceed(chain.request)
        return chain.proceed(chain.request.newBuilder().diskCacheKey(key).build())
    }
}
