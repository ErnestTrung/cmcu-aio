package com.ernestnguyen.cmcu.edux.ui.lessons

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.app.ShareCompat
import androidx.core.content.FileProvider
import com.ernestnguyen.cmcu.edux.data.EduxRepository
import com.ernestnguyen.cmcu.edux.data.SlideContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Twice the screen width leaves room to zoom in before it blurs. */
internal val Context.slideMaxWidth: Int get() = resources.displayMetrics.widthPixels.coerceAtLeast(720) * 2

/** A share of [slide]'s picture and notes. The notes go as a file too: assistants take files, but not always plain text with them. */
internal suspend fun slideShare(context: Context, repo: EduxRepository, slide: SlideContent): Intent {
    val bitmap = slide.image?.let { runCatching { repo.slideBitmap(it, context.slideMaxWidth) }.getOrNull() }
    val files = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "edux").apply { mkdirs() }
        // Named per slide, so an app that caches by address doesn't show the last one asked about.
        val id = slide.id.filter(Char::isLetterOrDigit)
        listOfNotNull(
            bitmap?.let { b -> File(dir, "slide-$id.png").apply { outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } },
            slide.notes?.let { File(dir, "notes-$id.txt").apply { writeText(it) } },
        )
    }
    if (files.isEmpty()) throw IOException("Slide ${slide.id} has nothing to share")
    val share = ShareCompat.IntentBuilder(context).setType("*/*")
    for (file in files) share.addStream(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
    return share.intent
}

/** Sends [share] to the app [packageName] names, or to whichever the student picks without one or when it isn't installed. */
internal fun Context.openAssistant(share: Intent, packageName: String?) {
    try {
        if (packageName != null) return startActivity(Intent(share).setPackage(packageName))
    } catch (_: ActivityNotFoundException) {
    }
    startActivity(Intent.createChooser(share, null))
}
