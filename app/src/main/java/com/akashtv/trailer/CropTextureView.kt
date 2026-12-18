package com.akashtv.trailer

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Matrix
import android.view.TextureView
import android.view.animation.DecelerateInterpolator

/**
 * A TextureView that fills its whole area with the video and crops the edges, like ContentScale.Crop
 * does for the backdrop image. TextureView is used instead of SurfaceView because its alpha can be
 * animated, which gives the clean fade in over the backdrop.
 *
 * Many trailers have black bars burned into the picture (a wide film inside a 16:9 frame). The view
 * can zoom past them: [measureRows] reads a frame for [BarFinder] and [showPicture] eases the zoom.
 */
internal class CropTextureView(context: Context) : TextureView(context) {
    private var videoWidth = 0
    private var videoHeight = 0
    private var pixelRatio = 1f
    /** Share of the frame height that holds picture. Below 1 when the video has bars. */
    private var pictureShare = 1f
    private var zoom: ValueAnimator? = null

    fun setVideoSize(width: Int, height: Int, ratio: Float) {
        videoWidth = width
        videoHeight = height
        pixelRatio = if (ratio > 0f) ratio else 1f
        applyCrop()
    }

    /** Zooms so that only the middle [share] of the frame height has to fill the view. */
    fun showPicture(share: Float) {
        zoom?.cancel()
        zoom = ValueAnimator.ofFloat(pictureShare, share.coerceIn(0.5f, 1f)).apply {
            duration = 700
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                pictureShare = it.animatedValue as Float
                applyCrop()
            }
            start()
        }
    }

    /**
     * Reads a small copy of the current frame and returns the brightest value of each row, or null when
     * the frame is too dark to tell anything. The crop is switched off for the read, so the copy is the
     * whole frame no matter how this Android version treats the view transform.
     */
    fun measureRows(): IntArray? {
        if (!isAvailable) return null
        val saved = Matrix()
        getTransform(saved)
        setTransform(null)
        val bitmap = try {
            getBitmap(Letterbox.SAMPLE_W, Letterbox.SAMPLE_H)
        } finally {
            setTransform(saved)
        }
        bitmap ?: return null
        return try {
            val px = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(px, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            Letterbox.rowPeaks(px, bitmap.width, bitmap.height)
        } finally {
            bitmap.recycle()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyCrop()
    }

    override fun onDetachedFromWindow() {
        zoom?.cancel()
        super.onDetachedFromWindow()
    }

    private fun applyCrop() {
        val scale = Letterbox.cropScale(width.toFloat(), height.toFloat(), videoWidth * pixelRatio, videoHeight.toFloat(), pictureShare)
            ?: return
        val m = Matrix()
        m.setScale(scale.first, scale.second, width / 2f, height / 2f)
        setTransform(m)
    }
}

/** The maths behind the crop and the bar detection, kept apart so it can be tested on the JVM. */
internal object Letterbox {
    const val SAMPLE_W = 96
    const val SAMPLE_H = 108

    /** A row counts as a bar when no pixel in it was ever brighter than this (0 to 255). */
    const val DARK = 28

    /** A frame only counts when some pixel in it is brighter than this. Fades and black cards are skipped. */
    const val LIT = 60

    /**
     * A picture smaller than this share of the frame is almost always a dark scene, not real bars.
     * The widest common film (2.76:1) still fills about 64 percent of a 16:9 frame.
     */
    const val MIN_SHARE = 0.62f

    /** Frames needed before the first guess. */
    const val MIN_FRAMES = 2

    /**
     * Scale for the TextureView transform. TextureView first stretches the frame to the view, then
     * this scale is applied around the centre. The result keeps the frame shape and makes the middle
     * [share] of its height (the part with picture) cover the whole view. Null when sizes are unknown.
     */
    fun cropScale(viewW: Float, viewH: Float, videoW: Float, videoH: Float, share: Float = 1f): Pair<Float, Float>? {
        if (viewW <= 0f || viewH <= 0f || videoW <= 0f || videoH <= 0f) return null
        // Screen pixels per video pixel, so that both the width and the picture band cover the view.
        val s = maxOf(viewW / videoW, viewH / (videoH * share))
        return (s * videoW / viewW) to (s * videoH / viewH)
    }

    /**
     * Brightest value (0 to 255) of each row of ARGB pixels, or null when the whole frame is too dark
     * to tell bars from picture.
     */
    fun rowPeaks(px: IntArray, w: Int, h: Int): IntArray? {
        var brightest = 0
        val peaks = IntArray(h) { y ->
            var peak = 0
            for (x in 0 until w) {
                val c = px[y * w + x]
                val luma = (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000
                if (luma > peak) peak = luma
            }
            if (peak > brightest) brightest = peak
            peak
        }
        return if (brightest > LIT) peaks else null
    }
}

/**
 * Finds black bars burned into a video from a few small frames. Bars stay black in every frame,
 * while the picture next to them lights up sooner or later, so each row keeps the brightest value it
 * has shown. The bars can only shrink as frames come in, which means the zoom only ever eases out.
 */
internal class BarFinder(private val height: Int = Letterbox.SAMPLE_H) {
    private val peaks = IntArray(height)
    var frames = 0
        private set

    fun add(rows: IntArray?) {
        if (rows == null || rows.size != height) return
        for (y in 0 until height) if (rows[y] > peaks[y]) peaks[y] = rows[y]
        frames++
    }

    /** Share of the frame height that held picture in any frame so far. Bars must sit on both edges. */
    fun share(): Float? {
        if (frames == 0) return null
        var top = 0
        while (top < height && peaks[top] <= Letterbox.DARK) top++
        var bottom = 0
        while (bottom < height && peaks[height - 1 - bottom] <= Letterbox.DARK) bottom++
        return (height - 2 * minOf(top, bottom)).toFloat() / height
    }

    /**
     * The share to zoom to: 1 when there are no bars worth cutting, null while it is too early to say.
     * One more sample row is cut on each side so no thin dark line is left at the edge.
     */
    fun target(): Float? {
        if (frames < Letterbox.MIN_FRAMES) return null
        val share = share() ?: return null
        if (share > 0.95f) return 1f
        if (share < Letterbox.MIN_SHARE) return null
        return share - 2f / height
    }
}
