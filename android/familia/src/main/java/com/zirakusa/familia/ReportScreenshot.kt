package com.zirakusa.familia

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/** The provider that shares report screenshots; its own class so it never clashes with an app's FileProvider. */
class ReportFiles : FileProvider()

/**
 * Stone's «Agitar para reportar» screenshot: what the person is looking at, so they don't have to take one and attach
 * it from the gallery. PixelCopy reads the window without any permission. The file stays in the app's cache (the last
 * five) and only leaves the phone if the person shares the report.
 */
object ReportScreenshot {
    private val io = Executors.newSingleThreadExecutor()

    fun capture(context: Context, done: (Uri?) -> Unit) {
        val activity = context.findActivity() ?: return done(null)
        val decor = activity.window.decorView
        if (decor.width <= 0 || decor.height <= 0) return done(null)
        val bitmap = runCatching { createBitmap(decor.width, decor.height) }.getOrNull() ?: return done(null)
        val main = Handler(Looper.getMainLooper())
        runCatching {
            PixelCopy.request(activity.window, bitmap, { result ->
                if (result != PixelCopy.SUCCESS) { bitmap.recycle(); done(null); return@request }
                io.execute {
                    val uri = runCatching { save(context.applicationContext, bitmap) }.getOrNull()
                    bitmap.recycle()
                    main.post { done(uri) }
                }
            }, main)
        }.onFailure { bitmap.recycle(); done(null) }
    }

    private fun save(context: Context, bitmap: Bitmap): Uri {
        val folder = File(context.cacheDir, "familia-reports").apply { mkdirs() }
        folder.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { it.delete() }
        val file = File(folder, "report-${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        return FileProvider.getUriForFile(context, "${context.packageName}.familia.reports", file)
    }
}
