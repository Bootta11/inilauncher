package app.olauncher.extras.wallpaper

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import app.olauncher.data.Prefs
import app.olauncher.extras.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Today's photo → Save" (Extras → Wallpaper): keeps the daily list photo on the wallpaper in the
 * phone's gallery, at full size. Runs only on tap; nothing at startup.
 *
 * Android 10+ saves into Pictures/Inilauncher through MediaStore, which needs no permission.
 * Older versions ask where to save with the system's save dialog ([writeTo]).
 */
object WallpaperSave {

    enum class Result { SAVED, ALREADY_SAVED, FAILED }

    const val FOLDER = "Inilauncher"
    private const val MIME = "image/jpeg"
    private const val FULL_WIDTH = 2560
    private const val MAX_BYTES = 20 * 1024 * 1024
    private const val TIMEOUT_MS = 30_000

    /** Today's wallpaper when it's a list photo that can be saved, else null (folder photos are already the user's). */
    fun current(context: Context): String? =
        Prefs(context).takeIf { it.dailyWallpaper }?.dailyWallpaperUrl?.takeIf(WallpaperList::isListImage)

    /** The same Unsplash photo at full size ([FULL_WIDTH] wide), or null for a URL the app doesn't trust. Pure. */
    fun fullSizeUrl(url: String): String? {
        if (!WallpaperList.isListImage(url)) return null
        return if (Regex("([?&])w=\\d+").containsMatchIn(url)) url.replace(Regex("([?&])w=\\d+"), "$1w=$FULL_WIDTH")
        else url + (if ('?' in url) "&" else "?") + "w=$FULL_WIDTH"
    }

    /** `unsplash-<photo id>.jpg`, the same for the same photo, so saving twice is noticed. Pure. */
    fun fileName(url: String): String {
        val path = try { java.net.URI(url).path.orEmpty() } catch (e: Exception) { "" }
        val last = path.substringAfterLast('/').removePrefix("photo-")
        return "unsplash-${safeName(last)}.jpg"
    }

    /** Keeps letters, digits and dashes, so a file name can't climb out of the folder. Pure. */
    internal fun safeName(raw: String): String =
        raw.filter { it.isLetterOrDigit() || it == '-' }.take(80).ifEmpty { "photo" }

    /** Android 10+: downloads [url] into Pictures/Inilauncher. */
    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun saveToGallery(context: Context, url: String): Result = withContext(Dispatchers.IO) {
        val full = fullSizeUrl(url) ?: return@withContext Result.FAILED
        val name = fileName(url)
        val resolver = context.contentResolver
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val path = "${Environment.DIRECTORY_PICTURES}/$FOLDER/"
        val exists = try {
            resolver.query(
                collection, arrayOf(MediaStore.Images.Media._ID),
                "${MediaStore.Images.Media.DISPLAY_NAME} = ? AND ${MediaStore.Images.Media.RELATIVE_PATH} = ?",
                arrayOf(name, path), null,
            )?.use { it.count > 0 } == true
        } catch (e: Exception) {
            false
        }
        if (exists) return@withContext Result.ALREADY_SAVED

        val bytes = Http.getBytes(full, TIMEOUT_MS, MAX_BYTES) ?: return@withContext Result.FAILED
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, MIME)
            put(MediaStore.Images.Media.RELATIVE_PATH, path)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val item = try {
            resolver.insert(collection, values)
        } catch (e: Exception) {
            null
        } ?: return@withContext Result.FAILED
        try {
            resolver.openOutputStream(item)!!.use { it.write(bytes) }
            resolver.update(item, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            Result.SAVED
        } catch (e: Exception) {
            try { resolver.delete(item, null, null) } catch (_: Exception) {}
            Result.FAILED
        }
    }

    /** Android 7–9: downloads [url] into [target], the file the user picked in the save dialog. */
    suspend fun writeTo(context: Context, url: String, target: Uri): Result = withContext(Dispatchers.IO) {
        val full = fullSizeUrl(url) ?: return@withContext Result.FAILED
        val bytes = Http.getBytes(full, TIMEOUT_MS, MAX_BYTES) ?: return@withContext Result.FAILED
        try {
            context.contentResolver.openOutputStream(target)!!.use { it.write(bytes) }
            Result.SAVED
        } catch (e: Exception) {
            Result.FAILED
        }
    }
}
