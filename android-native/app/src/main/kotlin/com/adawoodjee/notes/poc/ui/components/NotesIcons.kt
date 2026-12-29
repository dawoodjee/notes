package com.adawoodjee.notes.poc.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Verbatim Lucide v1.25.0 SVG paths (1.75dp round stroke, 24x24 grid) matching `components/icons.tsx`,
 * `lucide-react-native`, and `SmileMark` from `components/VersionRow.tsx` with zero icon-pack bloat.
 */
object NotesIcons {
    const val STROKE: Float = 1.75f

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()

    private fun ImageVector.Builder.svgPath(
        d: String,
        strokeWidth: Float = STROKE,
    ) {
        addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }

    private fun ImageVector.Builder.svgCircle(
        cx: Float,
        cy: Float,
        r: Float,
        strokeWidth: Float = STROKE,
    ) {
        val d = "M${cx - r} ${cy}a$r $r 0 1 0 ${r * 2f} 0a$r $r 0 1 0 ${-r * 2f} 0"
        svgPath(d, strokeWidth)
    }

    private fun ImageVector.Builder.svgFilledCircle(
        cx: Float,
        cy: Float,
        r: Float,
    ) {
        val d = "M${cx - r} ${cy}a$r $r 0 1 0 ${r * 2f} 0a$r $r 0 1 0 ${-r * 2f} 0"
        addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = SolidColor(Color.Black),
            stroke = null,
        )
    }

    private fun ImageVector.Builder.svgRoundRect(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        rx: Float,
        ry: Float = rx,
        strokeWidth: Float = STROKE,
    ) {
        val innerW = width - 2f * rx
        val innerH = height - 2f * ry
        val d = "M${x + rx} ${y}h${innerW}a$rx $ry 0 0 1 $rx ${ry}v${innerH}a$rx $ry 0 0 1 -$rx ${ry}h-${innerW}a$rx $ry 0 0 1 -$rx -${ry}v-${innerH}a$rx $ry 0 0 1 $rx -${ry}z"
        svgPath(d, strokeWidth)
    }

    private fun ImageVector.Builder.listLines() {
        svgPath("M10 6h11")
        svgPath("M10 12h11")
        svgPath("M10 18h11")
    }

    // --- Verbatim lucide-react-native v1.25.0 ---

    val ChevronLeft: ImageVector by lazy {
        icon("ChevronLeft") {
            svgPath("m15 18-6-6 6-6")
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            svgPath("m9 18 6-6-6-6")
        }
    }

    val Undo: ImageVector by lazy {
        icon("Undo2") {
            svgPath("M9 14 4 9l5-5")
            svgPath("M4 9h10.5a5.5 5.5 0 0 1 5.5 5.5a5.5 5.5 0 0 1-5.5 5.5H11")
        }
    }

    val Redo: ImageVector by lazy {
        icon("Redo2") {
            svgPath("m15 14 5-5-5-5")
            svgPath("M20 9H9.5A5.5 5.5 0 0 0 4 14.5A5.5 5.5 0 0 0 9.5 20H13")
        }
    }

    val Share: ImageVector by lazy {
        icon("Share") {
            svgPath("M12 2v13")
            svgPath("m16 6-4-4-4 4")
            svgPath("M4 12v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8")
        }
    }

    val MoreHorizontal: ImageVector by lazy {
        icon("Ellipsis") {
            svgFilledCircle(5f, 12f, 1.35f)
            svgFilledCircle(12f, 12f, 1.35f)
            svgFilledCircle(19f, 12f, 1.35f)
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            svgPath("M20 6 9 17l-5-5", strokeWidth = 2.0f)
        }
    }

    val Close: ImageVector by lazy {
        icon("X") {
            svgPath("M18 6 6 18")
            svgPath("m6 6 12 12")
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            svgPath("m21 21-4.34-4.34")
            svgCircle(11f, 11f, 8f)
        }
    }

    // Heavier 2.15 stroke matching OG NoteListPane.tsx compose button.
    val SquarePen: ImageVector by lazy {
        icon("SquarePen") {
            svgPath(
                "M12 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7",
                strokeWidth = 2.15f,
            )
            svgPath(
                "M18.375 2.625a1 1 0 0 1 3 3l-9.013 9.014a2 2 0 0 1-.853.505l-2.873.84a.5.5 0 0 1-.62-.62l.84-2.873a2 2 0 0 1 .506-.852z",
                strokeWidth = 2.15f,
            )
        }
    }

    val Pin: ImageVector by lazy {
        icon("Pin") {
            svgPath("M12 17v5")
            svgPath(
                "M9 10.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24V16a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V7a1 1 0 0 1 1-1 2 2 0 0 0 0-4H8a2 2 0 0 0 0 4 1 1 0 0 1 1 1z",
            )
        }
    }

    val PinOff: ImageVector by lazy {
        icon("PinOff") {
            svgPath("M12 17v5")
            svgPath("M15 9.34V7a1 1 0 0 1 1-1 2 2 0 0 0 0-4H7.89")
            svgPath("m2 2 20 20")
            svgPath("M9 9v1.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24V16a1 1 0 0 0 1 1h11")
        }
    }

    val Trash: ImageVector by lazy {
        icon("Trash2") {
            svgPath("M10 11v6")
            svgPath("M14 11v6")
            svgPath("M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6")
            svgPath("M3 6h18")
            svgPath("M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2")
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            svgPath(
                "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915",
            )
            svgCircle(12f, 12f, 3f)
        }
    }

    val ExternalLink: ImageVector by lazy {
        icon("ExternalLink") {
            svgPath("M15 3h6v6")
            svgPath("M10 14 21 3")
            svgPath("M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6")
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            svgRoundRect(3f, 11f, 18f, 11f, 2f)
            svgPath("M7 11V7a5 5 0 0 1 10 0v4")
        }
    }

    val Sync: ImageVector by lazy {
        icon("RefreshCw") {
            svgPath("M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8")
            svgPath("M21 3v5h-5")
            svgPath("M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16")
            svgPath("M8 16H3v5")
        }
    }

    val Highlighter: ImageVector by lazy {
        icon("Highlighter") {
            svgPath("m9 11-6 6v3h9l3-3")
            svgPath("m22 12-4.6 4.6a2 2 0 0 1-2.8 0l-5.2-5.2a2 2 0 0 1 0-2.8L14 4")
        }
    }

    val Quote: ImageVector by lazy {
        icon("Quote") {
            svgPath(
                "M16 3a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2 1 1 0 0 1 1 1v1a2 2 0 0 1-2 2 1 1 0 0 0-1 1v2a1 1 0 0 0 1 1 6 6 0 0 0 6-6V5a2 2 0 0 0-2-2z",
            )
            svgPath(
                "M5 3a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2 1 1 0 0 1 1 1v1a2 2 0 0 1-2 2 1 1 0 0 0-1 1v2a1 1 0 0 0 1 1 6 6 0 0 0 6-6V5a2 2 0 0 0-2-2z",
            )
        }
    }

    val Code: ImageVector by lazy {
        icon("Code") {
            svgPath("m16 18 6-6-6-6")
            svgPath("m8 6-6 6 6 6")
        }
    }

    val UserRound: ImageVector by lazy {
        icon("UserRound") {
            svgCircle(12f, 8f, 5f)
            svgPath("M20 21a8 8 0 0 0-16 0")
        }
    }

    val CircleCheck: ImageVector by lazy {
        icon("CircleCheck") {
            svgCircle(12f, 12f, 10f)
            svgPath("m9 12 2 2 4-4")
        }
    }

    val MonitorSmartphone: ImageVector by lazy {
        icon("MonitorSmartphone") {
            svgPath("M18 8V6a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2v7a2 2 0 0 0 2 2h8")
            svgPath("M10 19v-3.96 3.15")
            svgPath("M7 19h5")
            svgRoundRect(16f, 12f, 6f, 10f, 2f)
        }
    }

    val CloudOff: ImageVector by lazy {
        icon("CloudOff") {
            svgPath("M10.94 5.274A7 7 0 0 1 15.71 10h1.79a4.5 4.5 0 0 1 4.222 6.057")
            svgPath("M18.796 18.81A4.5 4.5 0 0 1 17.5 19H9A7 7 0 0 1 5.79 5.78")
            svgPath("m2 2 20 20")
        }
    }

    val Folder: ImageVector by lazy {
        icon("Folder") {
            svgPath(
                "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z",
            )
        }
    }

    val Copy: ImageVector by lazy {
        icon("Copy") {
            svgRoundRect(8f, 8f, 14f, 14f, 2f)
            svgPath("M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2")
        }
    }

    val Link: ImageVector by lazy {
        icon("Link") {
            svgPath("M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71")
            svgPath("M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71")
        }
    }

    val Image: ImageVector by lazy {
        icon("Image") {
            svgRoundRect(3f, 3f, 18f, 18f, 2f)
            svgCircle(9f, 9f, 2f)
            svgPath("m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21")
        }
    }

    // --- Verbatim custom aligned list icons from components/icons.tsx ---

    val BulletedList: ImageVector by lazy {
        icon("BulletedList") {
            svgPath("M4.5 6h.01M4.5 12h.01M4.5 18h.01", strokeWidth = 2.75f)
            listLines()
        }
    }

    val DashedList: ImageVector by lazy {
        icon("DashedList") {
            svgPath("M3.25 6h2.5M3.25 12h2.5M3.25 18h2.5")
            listLines()
        }
    }

    val NumberedList: ImageVector by lazy {
        icon("NumberedList") {
            svgPath("M3.6 4.2h1.1v4.4M3.5 8.6h2.4", strokeWidth = 1.5f)
            svgPath("M6 19.7H3.2c0-1 2.6-1.9 2.6-3.4a1.4 1.4 0 0 0-2.6-.9", strokeWidth = 1.5f)
            listLines()
        }
    }

    val Indent: ImageVector by lazy {
        icon("Indent") {
            svgPath("M3.5 9.25 6.25 12 3.5 14.75")
            listLines()
        }
    }

    val Outdent: ImageVector by lazy {
        icon("Outdent") {
            svgPath("M6.25 9.25 3.5 12l2.75 2.75")
            listLines()
        }
    }

    val CircleChecklist: ImageVector by lazy {
        icon("CircleChecklist") {
            svgPath("M5.5 6.5h.01", strokeWidth = 2f * 3.1f + STROKE)
            svgCircle(5.5f, 17.5f, 3.1f)
            svgPath("M13 6.5h8")
            svgPath("M13 17.5h8")
        }
    }

    // --- Verbatim SmileMark from components/VersionRow.tsx ---

    val SmileMark: ImageVector by lazy {
        icon("SmileMark") {
            svgPath("M3 10.5C8 17 16 16.5 21 8.5", strokeWidth = 2.6f)
        }
    }

    // --- Stage 1.2 verbatim lucide-react-native v1.25.0 ---

    val FolderPlus: ImageVector by lazy {
        icon("FolderPlus") {
            svgPath("M12 10v6")
            svgPath("M9 13h6")
            svgPath(
                "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z",
            )
        }
    }

    val FolderInput: ImageVector by lazy {
        icon("FolderInput") {
            svgPath(
                "M2 9V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H20a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-1",
            )
            svgPath("M2 13h10")
            svgPath("m9 16 3-3-3-3")
        }
    }

    val RotateCcw: ImageVector by lazy {
        icon("RotateCcw") {
            svgPath("M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8")
            svgPath("M3 3v5h5")
        }
    }

    val ChevronDown: ImageVector by lazy {
        icon("ChevronDown") {
            svgPath("m6 9 6 6 6-6")
        }
    }

    val ChevronUp: ImageVector by lazy {
        icon("ChevronUp") {
            svgPath("m18 15-6-6-6 6")
        }
    }

    val Pencil: ImageVector by lazy {
        icon("Pencil") {
            svgPath(
                "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z",
            )
            svgPath("m15 5 4 4")
        }
    }

    val Scroll: ImageVector by lazy {
        icon("Scroll") {
            svgPath("M19 17V5a2 2 0 0 0-2-2H4")
            svgPath(
                "M8 21h12a2 2 0 0 0 2-2v-1a1 1 0 0 0-1-1H11a1 1 0 0 0-1 1v1a2 2 0 1 1-4 0V5a2 2 0 1 0-4 0v2a1 1 0 0 0 1 1h3",
            )
        }
    }

    val Calendar: ImageVector by lazy {
        icon("Calendar") {
            svgPath("M8 2v4")
            svgPath("M16 2v4")
            svgRoundRect(3f, 4f, 18f, 18f, 2f)
            svgPath("M3 10h18")
        }
    }

    val Eye: ImageVector by lazy {
        icon("Eye") {
            svgPath(
                "M2.062 12.348a1 1 0 0 1 0-.696 10.75 10.75 0 0 1 19.876 0 1 1 0 0 1 0 .696 10.75 10.75 0 0 1-19.876 0",
            )
            svgCircle(12f, 12f, 3f)
        }
    }

    val EyeOff: ImageVector by lazy {
        icon("EyeOff") {
            svgPath(
                "M10.733 5.076a10.744 10.744 0 0 1 11.205 6.575 1 1 0 0 1 0 .696 10.747 10.747 0 0 1-1.444 2.49",
            )
            svgPath("M14.084 14.158a3 3 0 0 1-4.242-4.242")
            svgPath(
                "M17.479 17.499a10.75 10.75 0 0 1-15.417-5.151 1 1 0 0 1 0-.696 10.75 10.75 0 0 1 4.446-5.143",
            )
            svgPath("m2 2 20 20")
        }
    }

    val ArrowUp: ImageVector by lazy {
        icon("ArrowUp") {
            svgPath("m5 12 7-7 7 7")
            svgPath("M12 19V5")
        }
    }

    val ArrowDown: ImageVector by lazy {
        icon("ArrowDown") {
            svgPath("M12 5v14")
            svgPath("m19 12-7 7-7-7")
        }
    }
}
