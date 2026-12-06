package dev.yidy.mikva.ui

import android.app.Application
import coil.Coil
import coil.ImageLoader
import dev.yidy.mikva.BuildConfig
import dev.yidy.mikva.data.network.DomainAllowlistInterceptor
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil
import java.util.concurrent.TimeUnit

/**
 * Full-flavor initialization:
 * - Configures the full-flavor domain allowlist (Supabase + photo storage + Mapbox + Hebcal + mikva.yidy.dev)
 * - Initializes Coil image loader with the allowlisted OkHttpClient and a descriptive User-Agent (for Wikimedia)
 * - Initializes MapLibre Native Android and binds its HTTP stack to the same allowlisted OkHttpClient
 */
object FlavorInit {

    val FULL_EXTRA_HOSTS: Set<String> = setOf(
        // External open-data photo hosts (Wikimedia Commons + image CDN)
        "commons.wikimedia.org",
        "upload.wikimedia.org",
        // Mapbox tiles, styles, geocoding, and nearby hotel search
        "api.mapbox.com",
        "tiles.mapbox.com",
        "a.tiles.mapbox.com",
        "b.tiles.mapbox.com",
        "c.tiles.mapbox.com",
        "d.tiles.mapbox.com",
        // Hebcal Shabbat times
        "www.hebcal.com",
        "hebcal.com",
        // Mikva site
        "mikva.yidy.dev",
    )

    @Volatile
    private var sharedClient: OkHttpClient? = null

    fun allowedHosts(supabaseUrl: String = BuildConfig.SUPABASE_URL): Set<String> =
        DomainAllowlistInterceptor.allowedHostsFor(supabaseUrl, includeMikvaSite = true) + FULL_EXTRA_HOSTS

    fun fullHttpClient(supabaseUrl: String = BuildConfig.SUPABASE_URL): OkHttpClient {
        sharedClient?.let { return it }
        return synchronized(this) {
            sharedClient ?: OkHttpClient.Builder()
                .addInterceptor(DomainAllowlistInterceptor(allowedHosts(supabaseUrl)))
                .addInterceptor { chain ->
                    val req = chain.request().newBuilder()
                        .header("User-Agent", "MikvaAndroid/${BuildConfig.VERSION_NAME} (https://mikva.yidy.dev)")
                        .build()
                    chain.proceed(req)
                }
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(12, TimeUnit.SECONDS)
                .build()
                .also { sharedClient = it }
        }
    }

    fun initialize(application: Application) {
        val client = fullHttpClient(BuildConfig.SUPABASE_URL)
        Coil.setImageLoader {
            ImageLoader.Builder(application)
                .okHttpClient(client)
                .crossfade(true)
                .build()
        }
        // Order matters: MapLibre.getInstance must run BEFORE HttpRequestUtil is touched, because
        // HttpRequestUtil's static init reads MapLibre's context (v2-on-v3 launch crash, 2026-12-06).
        // A map failure must never stop the app from opening: the map tab just shows no tiles.
        runCatching {
            MapLibre.getInstance(application)
            HttpRequestUtil.setOkHttpClient(client)
        }.onFailure { android.util.Log.e("MikvaFlavorInit", "MapLibre init failed", it) }
    }
}
