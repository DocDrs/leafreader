package app.leafreader

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Optional accents from PR #1. The original paper tones and geometry remain the default. */
internal enum class HomeAccent(val id: String, val label: String, val light: Color?, val dark: Color?) {
    CLASSIC("classic", "朱砂", null, null),
    ACID("acid", "竹青", Color(0xFF4F7A5C), Color(0xFF9CC9A8)),
    FLAME("flame", "松烟", Color(0xFF3A3A38), Color(0xFFD6D2C8)),
    PRISM("prism", "青黛", Color(0xFF3D5A80), Color(0xFF9DB8DA));

    fun color(darkMode: Boolean): Color? = if (darkMode) dark else light

    companion object {
        fun fromId(id: String?): HomeAccent = entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}

internal val LocalHomeAccent = staticCompositionLocalOf { HomeAccent.CLASSIC }
