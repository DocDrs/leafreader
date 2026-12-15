package app.leafreader

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Optional accents from PR #1. The original paper tones and geometry remain the default. */
internal enum class HomeAccent(val id: String, val label: String, val light: Color?, val dark: Color?) {
    CLASSIC("classic", "经典", null, null),
    ACID("acid", "酸性电光", Color(0xFF506500), Color(0xFFD4FF00)),
    FLAME("flame", "机能烈焰", Color(0xFFB73321), Color(0xFFFF6C51)),
    PRISM("prism", "赛博棱镜", Color(0xFF5B21B6), Color(0xFF00F5D4));

    fun color(darkMode: Boolean): Color? = if (darkMode) dark else light

    companion object {
        fun fromId(id: String?): HomeAccent = entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}

internal val LocalHomeAccent = staticCompositionLocalOf { HomeAccent.CLASSIC }
