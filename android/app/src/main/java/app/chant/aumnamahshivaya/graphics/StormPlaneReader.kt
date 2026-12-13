package app.chant.aumnamahshivaya.graphics

import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.Buffer
import java.nio.ByteBuffer
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * Reads a plane of the storm atlas from its PNG a band (a row of tiles) at a time: an 8-bit grey PNG without alpha of the
 * plane's size, its grey values as they are (as iOS uploads them), a byte a pixel, each band scaled down tile by tile
 * when the plane's texture is smaller. Only a band is held. Off the main and GL threads; throws IOException if the PNG
 * isn't as packed.
 */
internal class StormPlaneReader(stream: InputStream, private val plane: KailashRenderer.StormAtlas.Plane) : AutoCloseable {
    private val data = DataInputStream(stream.buffered(1 shl 16))
    private val inflater = Inflater()
    private var row = ByteArray(plane.fromWidth + 1)
    private var previous = ByteArray(plane.fromWidth + 1)
    /** A band as read, before it is scaled down (only when it is). */
    private val fromBand = if (plane.isScaled) ByteArray(plane.fromBandBytes) else null
    private var bands = 0

    // a reader refused here is never returned to be closed: it closes itself
    init {
        try {
            val signature = ByteArray(8).also(data::readFully)
            if (!signature.contentEquals(PNG)) throw IOException("not a PNG")
        } catch (error: Throwable) {
            close()
            throw error
        }
    }

    /** The next band into `into` (at least `plane.bandBytes` long), from its start. */
    fun readBand(into: ByteBuffer) {
        if (bands >= plane.rows) throw IOException("no band left")
        bands += 1
        val rows = plane.fromTile.second
        val width = plane.fromWidth
        (into as Buffer).position(0)
        for (y in 0 until rows) {
            nextRow()
            if (fromBand == null) into.put(row, 1, width) else System.arraycopy(row, 1, fromBand, y * width, width)
        }
        if (fromBand != null) shrinkBand(fromBand, plane, into)
        (into as Buffer).position(0)
    }

    /** Inflates and unfilters the next row into `row` (its filter byte first), reading chunks as they are needed. */
    private fun nextRow() {
        val done = previous
        previous = row
        row = done
        var filled = 0
        while (filled < row.size) {
            if (inflater.needsInput()) nextData()
            val n = try {
                inflater.inflate(row, filled, row.size - filled)
            } catch (e: DataFormatException) {
                throw IOException(e)
            }
            if (n == 0 && (inflater.finished() || inflater.needsDictionary())) throw IOException("the image ends early")
            filled += n
        }
        unfilter(row, previous)
    }

    /** Hands the inflater the next image data chunk, checking the header on the way. */
    private fun nextData() {
        while (true) {
            val length = data.readInt()
            val type = String(ByteArray(4).also(data::readFully), Charsets.US_ASCII)
            val chunk = ByteArray(length).also(data::readFully)
            data.readInt()                                                   // its CRC
            when (type) {
                "IHDR" -> {
                    val header = ByteBuffer.wrap(chunk)
                    val ok = header.getInt() == plane.fromWidth && header.getInt() == plane.fromHeight &&
                        header.get().toInt() == 8 && header.get().toInt() == 0 &&       // 8 bits, grey, no alpha
                        header.get().toInt() == 0 && header.get().toInt() == 0 && header.get().toInt() == 0
                    if (!ok) throw IOException("not an 8-bit grey PNG of ${plane.fromWidth} × ${plane.fromHeight}")
                }
                "IDAT" -> {
                    inflater.setInput(chunk)
                    return
                }
                "IEND" -> throw IOException("the image ends early")
            }
        }
    }

    override fun close() {
        inflater.end()
        data.close()
    }

    companion object {
        private val PNG = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

        /**
         * Undoes a PNG row's filter (its first byte), one byte a pixel, given the row above (zeros above the first): each
         * filter its own loop, its first pixel (nothing to its left) apart. Throws IOException for a filter PNG hasn't.
         */
        private fun unfilter(row: ByteArray, above: ByteArray) {
            val n = row.size
            when (row[0].toInt()) {
                0 -> Unit                                                       // None
                1 -> for (i in 2 until n) row[i] = (row[i] + row[i - 1]).toByte()                          // Sub
                2 -> for (i in 1 until n) row[i] = (row[i] + above[i]).toByte()                            // Up
                3 -> {                                                                                      // Average
                    if (n > 1) row[1] = (row[1] + ((above[1].toInt() and 0xFF) shr 1)).toByte()
                    for (i in 2 until n) {
                        row[i] = (row[i] + (((row[i - 1].toInt() and 0xFF) + (above[i].toInt() and 0xFF)) shr 1)).toByte()
                    }
                }
                4 -> {                                                                                      // Paeth
                    if (n > 1) row[1] = (row[1] + above[1]).toByte()            // a and c are 0: Paeth picks b
                    for (i in 2 until n) {
                        val a = row[i - 1].toInt() and 0xFF
                        val b = above[i].toInt() and 0xFF
                        val c = above[i - 1].toInt() and 0xFF
                        val p = a + b - c
                        val pa = abs(p - a)
                        val pb = abs(p - b)
                        val pc = abs(p - c)
                        row[i] = (row[i] + if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c).toByte()
                    }
                }
                else -> throw IOException("PNG filter ${row[0].toInt() and 0xFF} doesn't exist")
            }
        }

        /**
         * A band of `plane.columns` tiles as read (`source`, `plane.fromTile` each) scaled down into `out` (`plane.tile`
         * each), each tile on its own (an average over the pixels each new one covers), so no tile's light bleeds into
         * its neighbour's.
         */
        fun shrinkBand(source: ByteArray, plane: KailashRenderer.StormAtlas.Plane, out: ByteBuffer) {
            val (fromWidth, fromHeight) = plane.fromTile
            val (tileWidth, tileHeight) = plane.tile
            val sx = fromWidth.toDouble() / tileWidth
            val sy = fromHeight.toDouble() / tileHeight
            val width = plane.width
            val stride = plane.fromWidth
            for (y in 0 until tileHeight) {
                val y0 = y * sy
                val top = floor(y0).toInt()
                val bottom = min(ceil(y0 + sy).toInt(), fromHeight)
                for (x in 0 until width) {
                    val tileX = x / tileWidth
                    val x0 = (x % tileWidth) * sx
                    val left = floor(x0).toInt()
                    val right = min(ceil(x0 + sx).toInt(), fromWidth)
                    var sum = 0
                    for (v in top until bottom) {
                        val at = v * stride + tileX * fromWidth
                        for (u in left until right) sum += source[at + u].toInt() and 0xFF
                    }
                    out.put(y * width + x, (sum / ((bottom - top) * (right - left))).toByte())
                }
            }
        }
    }
}
