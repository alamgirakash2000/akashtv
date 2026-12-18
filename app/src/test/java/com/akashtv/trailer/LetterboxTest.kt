package com.akashtv.trailer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LetterboxTest {
    private val w = Letterbox.SAMPLE_W
    private val h = Letterbox.SAMPLE_H

    /** A frame with [bar] black rows at the top and bottom and grey picture between. */
    private fun frame(barTop: Int, barBottom: Int = barTop, picture: Int = 0xFF808080.toInt()): IntArray =
        IntArray(w * h) { i ->
            val y = i / w
            if (y < barTop || y >= h - barBottom) 0xFF050505.toInt() else picture
        }

    @Test
    fun cropOfSixteenByNineIntoSixteenByNineIsNothing() {
        val (sx, sy) = Letterbox.cropScale(1920f, 1080f, 1280f, 720f)!!
        assertEquals(1f, sx, 1e-4f)
        assertEquals(1f, sy, 1e-4f)
    }

    @Test
    fun wideHeroCropsTopAndBottom() {
        // 16:9 video in a 1920 x 600 hero: the frame is 1.8 times taller than the view.
        val (sx, sy) = Letterbox.cropScale(1920f, 600f, 1280f, 720f)!!
        assertEquals(1f, sx, 1e-4f)
        assertEquals(1.8f, sy, 1e-3f)
    }

    @Test
    fun narrowViewCropsTheSides() {
        val (sx, sy) = Letterbox.cropScale(1000f, 1000f, 1280f, 720f)!!
        assertEquals(1280f / 720f, sx, 1e-3f)
        assertEquals(1f, sy, 1e-4f)
    }

    @Test
    fun barsAreZoomedPastInASixteenByNineView() {
        // A 2.39:1 film inside a 16:9 frame fills about 74 percent of the frame height.
        val share = 1280f / 2.39f / 720f
        val (sx, sy) = Letterbox.cropScale(1920f, 1080f, 1280f, 720f, share)!!
        assertEquals(sx, sy, 1e-4f)
        // The picture band (share of the frame) now covers the full view height.
        assertEquals(1f, sy * share, 1e-3f)
    }

    @Test
    fun barsDoNotMatterWhenTheHeroIsAlreadyWide() {
        val share = 0.74f
        assertEquals(Letterbox.cropScale(1920f, 600f, 1280f, 720f), Letterbox.cropScale(1920f, 600f, 1280f, 720f, share))
    }

    private fun finder(vararg frames: IntArray) =
        BarFinder(h).apply { frames.forEach { add(Letterbox.rowPeaks(it, w, h)) } }

    /** A frame whose picture is dark in its top and bottom [darkEdge] rows and bright in the middle. */
    private fun darkEdges(bar: Int, darkEdge: Int): IntArray = IntArray(w * h) { i ->
        val y = i / w
        when {
            y < bar || y >= h - bar -> 0xFF000000.toInt()
            y < bar + darkEdge || y >= h - bar - darkEdge -> 0xFF101010.toInt()
            else -> 0xFFC0C0C0.toInt()
        }
    }

    @Test
    fun measuresBurnedInBars() {
        assertEquals((h - 28).toFloat() / h, finder(frame(14), frame(14)).share()!!, 1e-4f)
        assertEquals((h - 30).toFloat() / h, finder(frame(14), frame(14)).target()!!, 1e-4f)
    }

    @Test
    fun oneFrameIsNotEnough() {
        assertNull(finder(frame(14)).target())
    }

    @Test
    fun frameWithoutBarsIsFull() {
        assertEquals(1f, finder(frame(0), frame(0)).target())
    }

    @Test
    fun darkSkyOnlyAtTheTopIsNotABar() {
        assertEquals(1f, finder(frame(barTop = 30, barBottom = 0), frame(barTop = 30, barBottom = 0)).target())
    }

    @Test
    fun blackFramesAndFadesAreSkipped() {
        val black = IntArray(w * h) { 0xFF000000.toInt() }
        val dim = IntArray(w * h) { 0xFF282828.toInt() }
        assertNull(Letterbox.rowPeaks(black, w, h))
        assertNull(Letterbox.rowPeaks(dim, w, h))
        val f = finder(black, dim, frame(14))
        assertEquals(1, f.frames)
        assertNull(f.target())
    }

    @Test
    fun darkSceneAloneDoesNotZoomFarIn() {
        // A logo on black fills only the middle third, which is not a believable film shape.
        assertNull(finder(frame(36), frame(36)).target())
    }

    @Test
    fun barsShrinkToTheTrueSizeAsThePictureLightsUp() {
        // The first frames are dark near the bars, so they look bigger than they are.
        val f = finder(darkEdges(bar = 14, darkEdge = 6), darkEdges(bar = 14, darkEdge = 6))
        assertEquals((h - 2 * 20 - 2).toFloat() / h, f.target()!!, 1e-4f)
        // A bright frame shows the real edge. The zoom can only ease out, never further in.
        f.add(Letterbox.rowPeaks(frame(14, picture = 0xFFE0E0E0.toInt()), w, h))
        assertEquals((h - 30).toFloat() / h, f.target()!!, 1e-4f)
        f.add(Letterbox.rowPeaks(darkEdges(bar = 14, darkEdge = 10), w, h))
        assertEquals((h - 30).toFloat() / h, f.target()!!, 1e-4f)
    }

    @Test
    fun scenesThatDisagreeStillGiveAnAnswer() {
        // Single frames that never match each other, the case that used to give up.
        val f = finder(darkEdges(14, 9), darkEdges(14, 2), darkEdges(14, 5), darkEdges(14, 0))
        assertEquals((h - 30).toFloat() / h, f.target()!!, 1e-4f)
    }

    @Test
    fun captionInOneBarKeepsTheSmallerCut() {
        val caption = frame(14).also { px -> for (x in 30 until 60) px[(h - 5) * w + x] = 0xFFFFFFFF.toInt() }
        // The bottom bar is now only 4 rows, so only 4 rows are cut from each side.
        assertEquals((h - 8 - 2).toFloat() / h, finder(caption, frame(14)).target()!!, 1e-4f)
    }
}
