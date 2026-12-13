package app.chant.aumnamahshivaya.graphics

import app.chant.aumnamahshivaya.Shared
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.ByteBuffer
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/** The storm atlas streamed a band at a time: its layout, the bands as decoded and scaled down, and the store. */
class StormAtlasTest {
    private val storm = Shared.kailash.storm

    @Test
    fun keepsTheAtlasAsPackedWhenTheGpuTakesIt() {
        val layout = KailashRenderer.stormLayout(storm, 16384)
        assertFalse(layout.isScaled)
        assertEquals(6912 to 7680, layout.blue.width to layout.blue.height)
        assertEquals(4608 to 2592, layout.chroma.width to layout.chroma.height)
        assertEquals(storm, layout.storm)
        // a band is a row of tiles: a few MB, never the whole plane
        assertEquals(6912 * 320, layout.blue.bandBytes)
        assertEquals(layout.blue.bandBytes * storm.rows, layout.blue.width * layout.blue.height)
        assertEquals(4608 * 108, layout.chroma.bandBytes)
    }

    @Test
    fun scalesBothPlanesByOneScaleToFitTheGpu() {
        val layout = KailashRenderer.stormLayout(storm, 4096)
        assertTrue(layout.isScaled)
        // 4096 / 7680 of each tile, rounded down, so both fit
        assertEquals(153 to 170, layout.blue.tile)
        assertEquals(51 to 57, layout.chroma.tile)
        assertTrue(layout.blue.width <= 4096 && layout.blue.height <= 4096)
        assertTrue(layout.chroma.width <= 4096 && layout.chroma.height <= 4096)
        assertEquals(listOf(153, 170), layout.storm.tile)
        assertEquals(listOf(51, 57), layout.storm.chromaTile)
        assertEquals(6912 * 320, layout.blue.fromBandBytes)
        assertEquals(153 * 24 * 170, layout.blue.bandBytes)
    }

    @Test
    fun readsTheChromaPlaneBandByBandAsAWholeDecodeReadsIt() =
        readsBandByBand(KailashRenderer.stormLayout(storm, 16384).chroma, "kailash-storm-chroma.png")

    @Test
    fun readsTheBluePlaneBandByBandAsAWholeDecodeReadsIt() =
        readsBandByBand(KailashRenderer.stormLayout(storm, 16384).blue, "kailash-storm.png")

    private fun readsBandByBand(plane: KailashRenderer.StormAtlas.Plane, name: String) {
        val file = Shared.file("chant-assets/$name")
        val image = ImageIO.read(file)
        val whole = ByteArray(plane.width * plane.height)
        image.raster.getDataElements(0, 0, plane.width, plane.height, whole)
        val band = ByteBuffer.allocateDirect(plane.bandBytes)
        val bytes = ByteArray(plane.bandBytes)
        StormPlaneReader(file.inputStream(), plane).use { reader ->
            for (i in 0 until plane.rows) {
                reader.readBand(band)
                band.get(bytes)
                assertArrayEquals("band $i", whole.copyOfRange(i * bytes.size, (i + 1) * bytes.size), bytes)
            }
        }
    }

    @Test
    fun readsAScaledPlaneBandByBandAsTheWholeDecodeScaledDown() {
        // what a GPU with GL_MAX_TEXTURE_SIZE below 7680 gets: each band's rows gathered, then scaled tile by tile
        val plane = KailashRenderer.stormLayout(storm, 4096).chroma
        assertTrue(plane.isScaled)
        val file = Shared.file("chant-assets/kailash-storm-chroma.png")
        val image = ImageIO.read(file)
        val whole = ByteArray(plane.fromWidth * plane.fromHeight)
        image.raster.getDataElements(0, 0, plane.fromWidth, plane.fromHeight, whole)
        val band = ByteBuffer.allocateDirect(plane.bandBytes)
        val bytes = ByteArray(plane.bandBytes)
        StormPlaneReader(file.inputStream(), plane).use { reader ->
            for (i in 0 until plane.rows) {
                reader.readBand(band)
                band.get(bytes)
                val rows = whole.copyOfRange(i * plane.fromBandBytes, (i + 1) * plane.fromBandBytes)
                assertArrayEquals("band $i", reference(rows, plane), bytes)
            }
        }
    }

    @Test
    fun scalesEachBandDownTileByTileAsTheWholePlaneWas() {
        val plane = KailashRenderer.StormAtlas.Plane(columns = 3, rows = 1, fromTile = 7 to 5, tile = 3 to 2)
        val source = ByteArray(plane.fromBandBytes) { ((it * 37 + it / 21 * 11) % 256).toByte() }
        val out = ByteBuffer.allocate(plane.bandBytes)
        StormPlaneReader.shrinkBand(source, plane, out)
        assertArrayEquals(reference(source, plane), out.array())
    }

    /** The whole-plane scaling the app used before streaming, on one band. */
    private fun reference(source: ByteArray, plane: KailashRenderer.StormAtlas.Plane): ByteArray {
        val (fromWidth, fromHeight) = plane.fromTile
        val (tileWidth, tileHeight) = plane.tile
        val sx = fromWidth.toDouble() / tileWidth
        val sy = fromHeight.toDouble() / tileHeight
        val out = ByteArray(plane.bandBytes)
        for (y in 0 until tileHeight) for (x in 0 until plane.width) {
            val tileX = x / tileWidth
            val top = floor(y * sy).toInt()
            val bottom = min(ceil(y * sy + sy).toInt(), fromHeight)
            val left = floor((x % tileWidth) * sx).toInt()
            val right = min(ceil((x % tileWidth) * sx + sx).toInt(), fromWidth)
            var sum = 0
            for (v in top until bottom) for (u in left until right) {
                sum += source[v * plane.fromWidth + tileX * fromWidth + u].toInt() and 0xFF
            }
            out[y * plane.width + x] = (sum / ((bottom - top) * (right - left))).toByte()
        }
        return out
    }

    @Test(expected = IOException::class)
    fun refusesWhatIsntAPng() {
        val plane = KailashRenderer.stormLayout(storm, 16384).chroma
        StormPlaneReader(ByteArrayInputStream(ByteArray(64)), plane).use { it.readBand(ByteBuffer.allocate(plane.bandBytes)) }
    }

    @Test
    fun aReaderRefusingWhatIsntAPngClosesItsStream() {
        val plane = KailashRenderer.stormLayout(storm, 16384).chroma
        var closed = false
        val stream = object : ByteArrayInputStream(ByteArray(4)) {
            override fun close() {
                closed = true
            }
        }
        assertThrows(IOException::class.java) { StormPlaneReader(stream, plane) }
        assertTrue(closed)
    }

    @Test(expected = IOException::class)
    fun refusesAPlaneOfAnotherSize() {
        val plane = KailashRenderer.stormLayout(storm, 16384).blue        // the chroma file isn't the blue plane's size
        StormPlaneReader(Shared.file("chant-assets/kailash-storm-chroma.png").inputStream(), plane).use {
            it.readBand(ByteBuffer.allocate(plane.bandBytes))
        }
    }
}
