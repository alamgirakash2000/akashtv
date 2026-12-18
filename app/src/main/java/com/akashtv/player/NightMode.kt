package com.akashtv.player

import android.media.audiofx.DynamicsProcessing

/**
 * Night mode squeezes the loud parts and lifts the quiet ones, so speech stays clear at low volume.
 * It runs on the player audio session. Some devices do not support it, and passthrough audio
 * (Dolby to the soundbar) never goes through it. In both cases nothing breaks, it just has no effect.
 */
class NightMode {
    private var effect: DynamicsProcessing? = null
    private var session = 0

    /** Returns false when the effect could not be started. */
    fun set(on: Boolean, audioSessionId: Int): Boolean {
        if (!on) {
            release()
            return true
        }
        if (audioSessionId <= 0) return false
        if (effect != null && session == audioSessionId) return true
        release()
        return try {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                CHANNELS,
                false, 0,
                true, 1,
                false, 0,
                true,
            ).build()
            // One wide band compressor: above -30 dB it squeezes 4 to 1, then makes up the level.
            val band = DynamicsProcessing.MbcBand(
                true, 20_000f, 5f, 120f, 4f, -30f, 8f, -90f, 1f, 0f, 9f,
            )
            config.setMbcBandAllChannelsTo(0, band)
            // The limiter catches explosions so the boost never clips.
            val limiter = DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -2f, 0f)
            config.setLimiterAllChannelsTo(limiter)
            config.setInputGainAllChannelsTo(3f)
            val fx = DynamicsProcessing(0, audioSessionId, config)
            fx.enabled = true
            effect = fx
            session = audioSessionId
            true
        } catch (t: Throwable) {
            release()
            false
        }
    }

    fun release() {
        runCatching { effect?.release() }
        effect = null
        session = 0
    }

    private companion object {
        const val CHANNELS = 2
    }
}
