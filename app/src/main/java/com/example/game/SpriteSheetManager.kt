package com.example.game

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Single sliced, tightly-cropped sprite drawing with exact foot/stance anchoring.
 * Because every cell is extracted into its own ImageBitmap, neighboring grid cells
 * can never bleed into each other and large 14-row sheets never exceed GL_MAX_TEXTURE_SIZE.
 */
data class SpriteFrame(
    val bitmap: ImageBitmap,
    val width: Int,
    val height: Int,
    val anchorXInCropped: Float,
    val rawContentHeight: Int,
    val cellIndex: Int,
)

data class LoadedSpriteSheet(
    val charId: String,
    val frameWidth: Int,
    val frameHeight: Int,
    val rows: Int,
    val cols: Int,
    val referenceHeight: Float,
    val rowFrames: Array<List<SpriteFrame>>,
) {
    /**
     * Returns the exact drawing for (row, frameIndex).
     * Never returns null if the sheet has at least one valid frame in that row (or Idle fallback),
     * eliminating mid-animation flicker back to the articulated stick figure.
     */
    fun getFrame(row: AnimRow, frameIndex: Int): SpriteFrame? {
        val frames = if (row.rowIndex in rowFrames.indices && rowFrames[row.rowIndex].isNotEmpty()) {
            rowFrames[row.rowIndex]
        } else {
            rowFrames.firstOrNull { it.isNotEmpty() } ?: return null
        }
        val safeIdx = if (row.loop) {
            Math.floorMod(frameIndex, frames.size)
        } else {
            frameIndex.coerceIn(0, frames.size - 1)
        }
        return frames[safeIdx]
    }
}

/**
 * Downloads 14-row sprite sheets asynchronously, auto-aligns grid cells (256x256 preferred,
 * proportional 6x14 fallback if CDN scaled), removes uniform opaque corner backgrounds via
 * border-only flood fill if needed, crops every single drawing tightly with exact 1px opaque
 * foot detection, computes ONE uniform standing referenceHeight per character, and caches
 * individual per-frame ImageBitmaps for crisp drawing-by-drawing playback.
 */
object SpriteSheetManager {
    private const val TAG = "SpriteSheetManager"
    private const val EXPECTED_ROWS = 14
    private const val EXPECTED_MAX_COLS = 6
    private const val ALPHA_THRESHOLD = 18

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val spriteCache = ConcurrentHashMap<String, LoadedSpriteSheet>()
    private val stageBitmapCache = ConcurrentHashMap<String, ImageBitmap>()

    fun getCachedSpriteSheet(charId: String): LoadedSpriteSheet? = spriteCache[charId]
    fun getCachedStageBitmap(stageId: String): ImageBitmap? = stageBitmapCache[stageId]

    suspend fun preloadCharacter(def: FighterDefinition): LoadedSpriteSheet? = withContext(Dispatchers.IO) {
        spriteCache[def.id]?.let { return@withContext it }
        val url = def.spriteSheetUrl.trim()
        if (url.isEmpty()) return@withContext null

        var sourceBitmap: Bitmap? = null
        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "image/png,image/webp,image/*")
                .build()
            val bytes = client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "HTTP ${resp.code} loading sprite sheet for ${def.id}: $url")
                    return@withContext null
                }
                resp.body?.bytes()
            } ?: return@withContext null

            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            sourceBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: run {
                Log.w(TAG, "Failed to decode sprite sheet bitmap for ${def.id}")
                return@withContext null
            }

            val bw = sourceBitmap.width
            val bh = sourceBitmap.height

            // Detect grid dimensions cleanly: exact 256x256 when matching, else proportional 6x14
            val fw: Int
            val fh: Int
            val cols: Int
            val rows: Int
            val exactDefGrid = def.frameWidth > 0 && def.frameHeight > 0 &&
                bw >= def.frameWidth * EXPECTED_MAX_COLS &&
                bh >= def.frameHeight * EXPECTED_ROWS &&
                bw % def.frameWidth == 0 &&
                bh % def.frameHeight == 0

            if (exactDefGrid) {
                fw = def.frameWidth
                fh = def.frameHeight
                cols = bw / fw
                rows = bh / fh
            } else if (bw >= EXPECTED_MAX_COLS * 32 && bh >= EXPECTED_ROWS * 32) {
                cols = EXPECTED_MAX_COLS
                rows = EXPECTED_ROWS
                fw = bw / cols
                fh = bh / rows
            } else {
                fw = def.frameWidth.coerceAtLeast(1).coerceAtMost(bw)
                fh = def.frameHeight.coerceAtLeast(1).coerceAtMost(bh)
                cols = (bw / fw).coerceAtLeast(1)
                rows = (bh / fh).coerceAtLeast(1)
            }

            // Detect if the sheet uses a solid opaque background instead of transparent alpha
            val bgColorToStrip = detectUniformOpaqueBackground(sourceBitmap)
            Log.i(
                TAG,
                "Loaded ${def.id}: ${bw}x${bh} -> grid ${cols}x${rows} (cell ${fw}x${fh}), stripBg=${bgColorToStrip != null}"
            )

            val allRowHeights = mutableListOf<Int>()
            val rowFrames = Array<List<SpriteFrame>>(rows) { r ->
                val expectedCount = AnimRow.entries.firstOrNull { it.rowIndex == r }?.frameCount ?: cols
                val maxColForRow = expectedCount.coerceAtMost(cols)
                val frames = mutableListOf<SpriteFrame>()
                for (c in 0 until maxColForRow) {
                    val frame = sliceAndAnalyzeCell(
                        sheet = sourceBitmap,
                        srcX = c * fw,
                        srcY = r * fh,
                        cellW = fw,
                        cellH = fh,
                        cellIndex = c,
                        bgColorToStrip = bgColorToStrip,
                    )
                    if (frame != null) {
                        frames += frame
                        if (r == AnimRow.IDLE.rowIndex) {
                            allRowHeights += frame.rawContentHeight
                        }
                    }
                }
                frames
            }

            // Compute ONE uniform standing reference height per character so crouching, jumping,
            // and punching NEVER balloon or shrink wildly between drawings.
            val referenceHeights = if (allRowHeights.isNotEmpty()) {
                allRowHeights
            } else {
                rowFrames.flatMap { list -> list.map { it.rawContentHeight } }
            }
            val refHeight = if (referenceHeights.isNotEmpty()) {
                val sorted = referenceHeights.sorted()
                sorted[sorted.size / 2].toFloat().coerceAtLeast(1f)
            } else {
                fh.toFloat().coerceAtLeast(1f)
            }

            val summary = AnimRow.entries.joinToString(", ") { row ->
                val count = if (row.rowIndex in rowFrames.indices) rowFrames[row.rowIndex].size else 0
                "${row.name}:$count/${row.frameCount}"
            }
            Log.i(TAG, "${def.id} sliced OK (refH=$refHeight) -> $summary")

            val sheet = LoadedSpriteSheet(
                charId = def.id,
                frameWidth = fw,
                frameHeight = fh,
                rows = rows,
                cols = cols,
                referenceHeight = refHeight,
                rowFrames = rowFrames,
            )
            spriteCache[def.id] = sheet
            sheet
        } catch (e: Exception) {
            Log.w(TAG, "Sprite sheet error for ${def.id}: ${e.message}", e)
            null
        } finally {
            try {
                sourceBitmap?.recycle()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun preloadStage(stage: StageDefinition): ImageBitmap? = withContext(Dispatchers.IO) {
        stageBitmapCache[stage.id]?.let { return@withContext it }
        val url = stage.imageUrl.trim()
        if (url.isEmpty()) return@withContext null

        try {
            val request = Request.Builder().url(url).build()
            val bytes = client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                resp.body?.bytes()
            } ?: return@withContext null

            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
            val img = bitmap.asImageBitmap()
            stageBitmapCache[stage.id] = img
            img
        } catch (e: Exception) {
            Log.w(TAG, "Stage image fallback for ${stage.id}: ${e.message}")
            null
        }
    }

    /**
     * Checks the 4 outer corners of the sheet. Returns the background ARGB color only if all
     * corners are fully opaque and share a nearly identical color (e.g. white/black/magenta sheet).
     */
    private fun detectUniformOpaqueBackground(bitmap: Bitmap): Int? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 4 || h < 4) return null
        val samples = intArrayOf(
            bitmap.getPixel(0, 0),
            bitmap.getPixel(w - 1, 0),
            bitmap.getPixel(0, h - 1),
            bitmap.getPixel(w - 1, h - 1),
        )
        if (samples.any { AndroidColor.alpha(it) < 230 }) return null
        val base = samples[0]
        val matches = samples.all { colorClose(it, base, tolerance = 22) }
        return if (matches) base else null
    }

    private fun colorClose(a: Int, b: Int, tolerance: Int): Boolean {
        val dr = abs(AndroidColor.red(a) - AndroidColor.red(b))
        val dg = abs(AndroidColor.green(a) - AndroidColor.green(b))
        val db = abs(AndroidColor.blue(a) - AndroidColor.blue(b))
        return dr <= tolerance && dg <= tolerance && db <= tolerance
    }

    /**
     * Flood-fills transparent alpha strictly from cell borders if a uniform solid background
     * was detected, preserving matching colors safely inside the fighter silhouette.
     */
    private fun stripBorderBackground(pixels: IntArray, w: Int, h: Int, bgColor: Int) {
        val visited = BooleanArray(w * h)
        val queue = ArrayDeque<Int>()
        val tolerance = 34

        fun enqueueIfMatch(x: Int, y: Int) {
            val idx = y * w + x
            if (!visited[idx] && colorClose(pixels[idx], bgColor, tolerance)) {
                visited[idx] = true
                queue.add(idx)
            }
        }

        for (x in 0 until w) {
            enqueueIfMatch(x, 0)
            enqueueIfMatch(x, h - 1)
        }
        for (y in 0 until h) {
            enqueueIfMatch(0, y)
            enqueueIfMatch(w - 1, y)
        }

        while (queue.isNotEmpty()) {
            val idx = queue.removeFirst()
            pixels[idx] = 0
            val x = idx % w
            val y = idx / w
            if (x > 0) enqueueIfMatch(x - 1, y)
            if (x + 1 < w) enqueueIfMatch(x + 1, y)
            if (y > 0) enqueueIfMatch(x, y - 1)
            if (y + 1 < h) enqueueIfMatch(x, y + 1)
        }
    }

    private fun sliceAndAnalyzeCell(
        sheet: Bitmap,
        srcX: Int,
        srcY: Int,
        cellW: Int,
        cellH: Int,
        cellIndex: Int,
        bgColorToStrip: Int?,
    ): SpriteFrame? {
        if (srcX + cellW > sheet.width || srcY + cellH > sheet.height) return null
        val pixels = IntArray(cellW * cellH)
        sheet.getPixels(pixels, 0, cellW, srcX, srcY, cellW, cellH)

        if (bgColorToStrip != null) {
            stripBorderBackground(pixels, cellW, cellH, bgColorToStrip)
        }

        // Exact 1px scan for tight opaque bounding box (ignore tiny stray dust specks via row/col check)
        var minX = cellW
        var maxX = -1
        var minY = cellH
        var maxY = -1
        var opaqueCount = 0

        for (y in 0 until cellH) {
            val rowOffset = y * cellW
            for (x in 0 until cellW) {
                val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
                if (alpha > ALPHA_THRESHOLD) {
                    opaqueCount++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        // Empty or dust-only cell
        if (opaqueCount < 24 || maxX <= minX || maxY <= minY) return null

        val cropW = (maxX - minX + 1).coerceAtLeast(1)
        val cropH = (maxY - minY + 1).coerceAtLeast(1)

        // Compute horizontal stance anchor from the bottom 25% of the character (the planted feet!)
        // so punches/kicks extend outward cleanly instead of shifting the whole fighter backward.
        val feetBandTop = (maxY - (cropH * 0.25f).toInt()).coerceAtLeast(minY)
        var feetSumX = 0L
        var feetCount = 0L
        for (y in feetBandTop..maxY) {
            val rowOffset = y * cellW
            for (x in minX..maxX) {
                val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
                if (alpha > ALPHA_THRESHOLD) {
                    feetSumX += (x - minX)
                    feetCount++
                }
            }
        }
        val anchorXInCropped = if (feetCount > 0L) {
            (feetSumX.toFloat() / feetCount.toFloat()).coerceIn(0f, cropW.toFloat())
        } else {
            cropW * 0.5f
        }

        // Copy tightly cropped drawing into its own standalone Bitmap (ZERO bleed!)
        val croppedPixels = IntArray(cropW * cropH)
        for (row in 0 until cropH) {
            System.arraycopy(
                pixels,
                (minY + row) * cellW + minX,
                croppedPixels,
                row * cropW,
                cropW,
            )
        }
        val frameBitmap = Bitmap.createBitmap(croppedPixels, cropW, cropH, Bitmap.Config.ARGB_8888)
        return SpriteFrame(
            bitmap = frameBitmap.asImageBitmap(),
            width = cropW,
            height = cropH,
            anchorXInCropped = anchorXInCropped,
            rawContentHeight = cropH,
            cellIndex = cellIndex,
        )
    }
}
