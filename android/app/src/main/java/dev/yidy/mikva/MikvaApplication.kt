package dev.yidy.mikva

import android.app.Application
import dev.yidy.mikva.data.MikvaRepository
import dev.yidy.mikva.data.cache.DiskOfflineCache
import dev.yidy.mikva.data.cache.FavoritesStore
import dev.yidy.mikva.data.network.SupabaseApi
import dev.yidy.mikva.ui.FlavorInit

class MikvaApplication : Application() {

    lateinit var api: SupabaseApi
        private set

    lateinit var repository: MikvaRepository
        private set

    lateinit var favoritesStore: FavoritesStore
        private set

    override fun onCreate() {
        super.onCreate()
        api = SupabaseApi(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            anonKey = BuildConfig.SUPABASE_ANON_KEY,
        )
        repository = MikvaRepository(
            api = api,
            cache = DiskOfflineCache(cacheDir),
        )
        favoritesStore = FavoritesStore(filesDir)
        FlavorInit.initialize(this)
    }
}
