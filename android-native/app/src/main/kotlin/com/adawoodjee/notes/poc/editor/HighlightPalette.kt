package com.adawoodjee.notes.poc.editor

import com.adawoodjee.notes.core.document.HtmlCodec
import com.adawoodjee.notes.core.document.Mark
import java.util.Locale

/**
 * 5-hue highlight palette matching `lib/notes/colourPalette.ts` (Apple Notes menu order).
 *
 * Each highlight draws text IN [hex] (`#RRGGBB`) over a 20% translucent tint (`#RRGGBB33` in CSS,
 * `0x33RRGGBB` in Android ARGB) so every hue stays readable on both warm-stone light and dark themes.
 */
enum class HighlightHue(
    val key: String,
    val label: String,
    val hex: String,
) {
    PURPLE("purple", "Purple", "#A740DB"),
    PINK("pink", "Pink", "#DD002A"),
    ORANGE("orange", "Orange", "#A96300"),
    MINT("mint", "Mint", "#00817B"),
    BLUE("blue", "Blue", "#006EE7");

    val rgb: Int = hex.substring(1).toInt(16)
}

object HighlightPalette {
    const val TINT_ALPHA: String = "33"
    private const val TINT_ALPHA_BYTE: Int = 0x33

    val DEFAULT_HUE: HighlightHue = HighlightHue.PURPLE

    private val HEX_COLOR_RE = Regex("^#([0-9a-f]{3,8})$", RegexOption.IGNORE_CASE)
    private val RGB_FUNC_RE = Regex("^rgba?\\(([^)]+)\\)$", RegexOption.IGNORE_CASE)
    private val STYLE_ATTR_RE = Regex("\\bstyle=\"([^\"]*)\"", RegexOption.IGNORE_CASE)

    /**
     * Returns `(foregroundArgb, backgroundArgb)` as Android `#AARRGGBB` color ints:
     * foreground is opaque `0xFFRRGGBB` and background is 20%-alpha `0x33RRGGBB`.
     */
    fun styleColors(hue: HighlightHue): Pair<Int, Int> {
        val fg = 0xFF000000.toInt() or hue.rgb
        val bg = (TINT_ALPHA_BYTE shl 24) or hue.rgb
        return fg to bg
    }

    /**
     * Normalises CSS `#rgb`, `#rgba`, `#rrggbb`, `#rrggbbaa`, or `rgb()`/`rgba()` into uppercase `#RRGGBB`
     * (dropping alpha, matching `normaliseHex` in `lib/notes/colourPalette.ts`).
     */
    fun normaliseCssHex(cssColor: String?): String? {
        if (cssColor.isNullOrBlank()) return null
        val trimmed = cssColor.trim()

        val hexMatch = HEX_COLOR_RE.matchEntire(trimmed)
        if (hexMatch != null) {
            val raw = hexMatch.groupValues[1]
            val rgb6 = when (raw.length) {
                3, 4 -> buildString(6) {
                    for (i in 0 until 3) {
                        append(raw[i])
                        append(raw[i])
                    }
                }
                6, 8 -> raw.substring(0, 6)
                else -> return null
            }
            return "#${rgb6.uppercase(Locale.ROOT)}"
        }

        val rgbMatch = RGB_FUNC_RE.matchEntire(trimmed)
        if (rgbMatch != null) {
            val parts = rgbMatch.groupValues[1].split(',').map { it.trim() }
            if (parts.size in 3..4) {
                val r = parts[0].toIntOrNull()?.coerceIn(0, 255) ?: return null
                val g = parts[1].toIntOrNull()?.coerceIn(0, 255) ?: return null
                val b = parts[2].toIntOrNull()?.coerceIn(0, 255) ?: return null
                return String.format(Locale.ROOT, "#%02X%02X%02X", r, g, b)
            }
        }

        return null
    }

    fun hueOfCssColor(cssColor: String?): HighlightHue? {
        val normalized = normaliseCssHex(cssColor) ?: return null
        return HighlightHue.entries.firstOrNull { it.hex == normalized }
    }

    fun hueOfArgb(argb: Int?): HighlightHue? {
        if (argb == null) return null
        val rgb = argb and 0x00FFFFFF
        return HighlightHue.entries.firstOrNull { it.rgb == rgb }
    }

    fun hueOfSpan(span: HighlightMarkSpan): HighlightHue? {
        hueOfArgb(span.textColor)?.let { return it }
        span.sourceMark?.let { mark ->
            val rawStyle = STYLE_ATTR_RE.find(mark.open)?.groupValues?.get(1)?.let(HtmlCodec::decodeEntities)
                ?: mark.key.removePrefix("style=")
            var fgCss: String? = null
            var bgCss: String? = null
            for (decl in rawStyle.split(';')) {
                val colon = decl.indexOf(':')
                if (colon <= 0) continue
                val prop = decl.substring(0, colon).trim().lowercase(Locale.ROOT)
                val value = decl.substring(colon + 1).trim()
                when (prop) {
                    "color" -> fgCss = value
                    "background-color", "background" -> bgCss = value
                }
            }
            hueOfCssColor(fgCss)?.let { return it }
            hueOfCssColor(bgCss)?.let { return it }
        }
        return hueOfArgb(span.bgColor)
    }

    fun htmlOpenTag(hue: HighlightHue): String =
        "<span style=\"color: ${hue.hex}; background-color: ${hue.hex}$TINT_ALPHA\">"

    fun toMark(hue: HighlightHue): Mark {
        val fgLower = hue.hex.lowercase(Locale.ROOT)
        val bgLower = "$fgLower${TINT_ALPHA.lowercase(Locale.ROOT)}"
        return Mark(
            tag = "span",
            key = "style=background-color:$bgLower;color:$fgLower",
            open = htmlOpenTag(hue),
        )
    }

    /**
     * Converts an Android `#AARRGGBB` int to CSS `#RRGGBB` (if opaque) or `#RRGGBBAA` (if translucent).
     */
    fun argbToCssHex(color: Int): String {
        val alpha = (color ushr 24) and 0xFF
        val rgb = color and 0x00FFFFFF
        return if (alpha == 0xFF) {
            String.format(Locale.ROOT, "#%06X", rgb)
        } else {
            String.format(Locale.ROOT, "#%06X%02X", rgb, alpha)
        }
    }
}
