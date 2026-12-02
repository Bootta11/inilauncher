package app.olauncher.extras

import app.olauncher.extras.wallpaper.WallpaperSave
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WallpaperSaveTest {

    private val listUrl = "https://images.unsplash.com/photo-1628498188873-579210ce622e?w=1440&q=85&fit=max"

    @Test
    fun asksUnsplashForTheFullSize() {
        assertEquals(
            "https://images.unsplash.com/photo-1628498188873-579210ce622e?w=2560&q=85&fit=max",
            WallpaperSave.fullSizeUrl(listUrl),
        )
        assertEquals("https://images.unsplash.com/photo-1?q=85&w=2560", WallpaperSave.fullSizeUrl("https://images.unsplash.com/photo-1?q=85"))
        assertEquals("https://images.unsplash.com/photo-1?w=2560", WallpaperSave.fullSizeUrl("https://images.unsplash.com/photo-1"))
    }

    @Test
    fun onlySavesFromUnsplash() {
        assertNull(WallpaperSave.fullSizeUrl("https://example.com/photo-1.jpg"))
        assertNull(WallpaperSave.fullSizeUrl("http://images.unsplash.com/photo-1"))
        assertNull(WallpaperSave.fullSizeUrl("content://media/external/images/media/12"))
    }

    @Test
    fun namesTheFileAfterThePhoto() {
        assertEquals("unsplash-1628498188873-579210ce622e.jpg", WallpaperSave.fileName(listUrl))
        assertEquals("unsplash-photo.jpg", WallpaperSave.fileName("https://images.unsplash.com/"))
        assertEquals("unsplash-passwd.jpg", WallpaperSave.fileName("https://images.unsplash.com/..%2F..%2Fetc%2Fpasswd"))
    }
}
