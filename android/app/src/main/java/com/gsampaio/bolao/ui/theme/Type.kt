package com.gsampaio.bolao.ui.theme

import android.content.res.AssetManager
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontFamily
import kotlin.math.floor

/** Keep variable font axes identical on Compose text, Canvas and GL texture labels. */
class Lettering(assets: AssetManager) {
    val thermal: Typeface = Typeface.createFromAsset(assets, "VT323-Regular.ttf")
    val title: Typeface = Typeface.Builder(assets, "Archivo-Italic.ttf")
        .setFontVariationSettings("'wght' 900, 'wdth' 112").build()!!
    private val jost = listOf(500, 600, 800).associateWith {
        Typeface.Builder(assets, "Jost.ttf").setFontVariationSettings("'wght' $it").build()!!
    }

    val titleFamily = FontFamily(title)
    val slipFamily = jost.mapValues { FontFamily(it.value) }

    fun slip(weight: Int = 500): Typeface = jost.getValue(weight)

    fun titleSize(name: String): Float {
        val nominal = floor(226f / maxOf(5, name.length) / .72f).coerceIn(15f, 31f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = title; textSize = nominal }
        return nominal * minOf(1f, 223f / paint.measureText(name).coerceAtLeast(1f))
    }
}

val LocalType = staticCompositionLocalOf<Lettering> { error("Missing printed fonts") }
