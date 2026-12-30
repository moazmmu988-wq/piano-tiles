package com.moaz.pianotiles

import android.graphics.Color

class Theme(
    val name: String,
    val top: Int,
    val bottom: Int,
    val accent: Int,
    val tile: Int,
    val dark: Int,
    val glow: Int
)

object Themes {
    val all = listOf(
        Theme("أصفر", 0xFFFFD35C.toInt(), 0xFFF2A007.toInt(), 0xFFFF4D4D.toInt(), 0xFFFDFDFD.toInt(), 0xFF14141A.toInt(), 0xFFFFF3C4.toInt()),
        Theme("أخضر", 0xFF7DE0A6.toInt(), 0xFF0FA46B.toInt(), 0xFFFF5A5A.toInt(), 0xFFFBFDFC.toInt(), 0xFF0C1A15.toInt(), 0xFFD9FFE9.toInt()),
        Theme("أزرق", 0xFF6FC7FF.toInt(), 0xFF2A5BE0.toInt(), 0xFFFF5A5A.toInt(), 0xFFFAFCFF.toInt(), 0xFF0A1024.toInt(), 0xFFDCEBFF.toInt()),
        Theme("بنفسجي", 0xFFC08BFF.toInt(), 0xFF5B2BD6.toInt(), 0xFFFF5A5A.toInt(), 0xFFFCFAFF.toInt(), 0xFF130A24.toInt(), 0xFFEEDCFF.toInt()),
        Theme("وردي", 0xFFFF9BC0.toInt(), 0xFFD62E6B.toInt(), 0xFFFF5A5A.toInt(), 0xFFFFFBFD.toInt(), 0xFF1E0913.toInt(), 0xFFFFE0EC.toInt()),
        Theme("ليلي", 0xFF2C2F3A.toInt(), 0xFF0A0B10.toInt(), 0xFFFF4D4D.toInt(), 0xFFEDEFF5.toInt(), 0xFF05060A.toInt(), 0xFF3A3F52.toInt())
    )
}
