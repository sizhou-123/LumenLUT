package studio.sonylut.android

import android.app.Application
import java.io.File

class StudioApplication : Application() {
    // Survives Activity recreation, so old and new screens cannot race durable writes.
    val worker = java.util.concurrent.Executors.newSingleThreadExecutor()

    override fun onCreate() {
        super.onCreate()
        File(cacheDir,"photo-work").deleteRecursively()
    }
}
