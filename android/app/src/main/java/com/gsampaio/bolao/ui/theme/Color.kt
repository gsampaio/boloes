package com.gsampaio.bolao.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
class Ink(val dark: Boolean) {
    private fun pair(light: Int, night: Int) = Color((if (dark) night else light) or 0xff000000.toInt())

    val desk = pair(0xececf1, 0x000000)
    val paper = pair(0xffffff, 0x232528)
    val text = pair(0x1d1f22, 0xf0f0ec)
    val muted = pair(0x5f6266, 0xa3a7ab)
    val blue = pair(0x74b4dc, 0x33698d)
    val wave = pair(0xdeecf5, 0x29343c)
    val field = pair(0xfbf3cb, 0x2b281b)
    val number = pair(0xa8431f, 0xf2a583)
    val pen = pair(0x2b1a4a, 0xcfc5ff)
    val go = pair(0x0b7a4f, 0x40cf91)
    val onGo = pair(0xffffff, 0x04231a)
    val ring = pair(0xd3301f, 0xff7867)
}

val LocalInk = staticCompositionLocalOf { Ink(false) }
