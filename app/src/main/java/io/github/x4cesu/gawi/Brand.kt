package io.github.x4cesu.gawi

import androidx.compose.ui.graphics.Color
import io.github.x4cesu.gawi.kit.AppColors

/** What makes this app itself. Colours come from design/DESIGN.md. */
object Brand {
    const val NAME = "Gawi"
    const val FILE_ENDING = "gawi"

    val light = AppColors(
        background = Color(0xFFFFF1DC), bar = Color(0xFFFFFFFF), ink = Color(0xFF1F3D30), soft = Color(0xFF5A6F60), line = Color(0xFFE9D3B0),
        main = Color(0xFF2E5B45), onMain = Color(0xFFFFFFFF), highlight = Color(0xFFE85D3F), bad = Color(0xFFA93419),
    )
    val dark = AppColors(
        background = Color(0xFF000000), bar = Color(0xFF121C17), ink = Color(0xFFF3F7F1), soft = Color(0xFFA9BBAF), line = Color(0xFF2A3A32),
        main = Color(0xFF8FD0AE), onMain = Color(0xFF06291A), highlight = Color(0xFFFF8A6E), bad = Color(0xFFFFA08A),
    )
}
