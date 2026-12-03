package dev.pocketfront

import android.app.Application
import android.os.StrictMode
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache

class App : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        // A few emulators only accept file:// paths. Android blocks handing those to other
        // apps by default, so turn that check off, like other emulation frontends do.
        StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().build())
    }

    // Downloaded box art is kept on disk so it only downloads once.
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("boxart"))
                .maxSizeBytes(512L * 1024 * 1024)
                .build()
        }
        .respectCacheHeaders(false)
        .crossfade(true)
        .build()
}
