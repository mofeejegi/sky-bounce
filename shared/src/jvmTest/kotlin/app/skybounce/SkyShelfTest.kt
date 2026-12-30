package app.skybounce

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import app.skybounce.render.LayeredSky
import app.skybounce.render.SKY_KEYS
import app.skybounce.render.SkyShelf
import app.skybounce.render.picturesOf
import app.skybounce.render.readSky
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Only a few skies fit in memory. The one she is in must not be the one that makes room. */
class SkyShelfTest {
    @AfterTest fun putBack() { SkyShelf.instant = null; SkyShelf.asking = true }

    @Test fun theSkySheIsInStaysWhenAnotherArrives() {
        SkyShelf.instant = { LayeredSky(SKY_KEYS[it], NoPicture(), emptyList()) }
        // the Moon's first sky, then a run through Earth's first three, then back to the Moon
        for (zone in listOf(7, 0, 1, 2)) SkyShelf.want(zone)
        SkyShelf.want(7)
        SkyShelf.want(8)
        assertNotNull(SkyShelf[7], "the sky she is in was dropped")
        assertNotNull(SkyShelf[8])
        assertNull(SkyShelf[0], "the sky unused for longest should have made room")
        assertTrue(SKY_KEYS.indices.count { SkyShelf[it] != null } <= 4)
    }

    @Test fun aSkyShePassedLongAgoIsLetGo() {
        SkyShelf.instant = { LayeredSky(SKY_KEYS[it], NoPicture(), emptyList()) }
        for (zone in listOf(0, 1)) SkyShelf.want(zone)
        repeat(400) { SkyShelf.want(1) }
        SkyShelf.want(2)
        assertNull(SkyShelf[0], "nobody has seen this sky for hundreds of frames")
        assertNotNull(SkyShelf[1])
        assertNotNull(SkyShelf[2])
    }

    @Test fun everyPictureOfASkyIsAskedForOnce() = runBlocking {
        val text = "# a hill, twice\nair moon_sky q=93\ncut hill 1 2\nland  hill  pan=0.1\ndrift rock w=20 # near\n\nleft  hill  front=1\n"
        val asked = ArrayList<String>()
        val sky = readSky("luna1", text) { asked += it; NoPicture() }
        assertEquals(listOf("luna1_hill", "luna1_rock", "luna1_air"), asked)
        assertEquals(picturesOf("luna1", text) + "luna1_air", asked.toSet())
        assertEquals(3, sky.all.size)
    }

    @Test fun theRehearsalLoadsNoSkies() {
        SkyShelf.instant = { LayeredSky(SKY_KEYS[it], NoPicture(), emptyList()) }
        SkyShelf.asking = false
        SkyShelf.want(17)
        SkyShelf.asking = true
        assertNull(SkyShelf[17])
    }
}

/** A picture with nothing in it: these tests run without the graphics library. */
private class NoPicture : ImageBitmap {
    override val width = 1
    override val height = 1
    override val colorSpace: ColorSpace = ColorSpaces.Srgb
    override val hasAlpha = true
    override val config = ImageBitmapConfig.Argb8888
    override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
    override fun prepareToDraw() = Unit
}
