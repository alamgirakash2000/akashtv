package com.akashtv.player

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.os.Build
import androidx.annotation.OptIn
import androidx.core.content.res.ResourcesCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.akashtv.R

/** Subtitle font and style. Bangla must render even where Fire OS ships no Bengali font. */
@OptIn(UnstableApi::class)
object SubtitleLook {

    private var cached: Typeface? = null

    fun typeface(context: Context): Typeface {
        cached?.let { return it }
        val tf = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val res = context.resources
                val weight = "'wght' 560"
                val latin = Font.Builder(res, R.font.inter).setFontVariationSettings(weight).build()
                val bangla = Font.Builder(res, R.font.noto_sans_bengali).setFontVariationSettings(weight).build()
                Typeface.CustomFallbackBuilder(FontFamily.Builder(latin).build())
                    .addCustomFallback(FontFamily.Builder(bangla).build())
                    .setStyle(FontStyle(560, FontStyle.FONT_SLANT_UPRIGHT))
                    .build()
            } else {
                // Android 9 has no custom fallback. Noto Sans Bengali first, the system font covers the rest.
                ResourcesCompat.getFont(context, R.font.noto_sans_bengali)
            }
        }.getOrNull() ?: Typeface.DEFAULT_BOLD
        cached = tf
        return tf
    }

    fun apply(view: SubtitleView, style: SubtitleStyle, typeface: Typeface) {
        val text = style.textColor.toInt()
        val caption = when (style.background) {
            0 -> CaptionStyleCompat(text, Color.TRANSPARENT, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, 0xCC000000.toInt(), typeface)
            2 -> CaptionStyleCompat(text, 0xB3000000.toInt(), Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_NONE, Color.TRANSPARENT, typeface)
            else -> CaptionStyleCompat(text, Color.TRANSPARENT, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW, 0xF0000000.toInt(), typeface)
        }
        view.setApplyEmbeddedStyles(false)
        view.setApplyEmbeddedFontSizes(false)
        view.setStyle(caption)
        val size = style.sizePercent.coerceIn(50, 200) / 100f
        view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * 1.1f * size)
        view.setBottomPaddingFraction(style.bottomPercent.coerceIn(0, 40) / 100f)
    }
}
