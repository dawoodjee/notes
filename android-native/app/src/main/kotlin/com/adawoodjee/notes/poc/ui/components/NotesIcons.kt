package com.adawoodjee.notes.poc.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Unified 1.75dp round-stroke icon set on a 24x24 grid, matching `components/icons.tsx`
 * and Lucide paths with zero icon-pack bloat.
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

    private fun ImageVector.Builder.strokePath(
        strokeWidth: Float = STROKE,
        block: PathBuilder.() -> Unit,
    ) {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        )
    }

    private fun ImageVector.Builder.listLines() {
        strokePath {
            moveTo(10f, 6f); horizontalLineToRelative(11f)
            moveTo(10f, 12f); horizontalLineToRelative(11f)
            moveTo(10f, 18f); horizontalLineToRelative(11f)
        }
    }

    val ChevronLeft: ImageVector by lazy {
        icon("ChevronLeft") {
            strokePath {
                moveTo(15f, 18f); lineTo(9f, 12f); lineTo(15f, 6f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            strokePath {
                moveTo(9f, 18f); lineTo(15f, 12f); lineTo(9f, 6f)
            }
        }
    }

    val Undo: ImageVector by lazy {
        icon("Undo") {
            strokePath {
                moveTo(9f, 14f); lineTo(4f, 9f); lineTo(9f, 4f)
            }
            strokePath {
                moveTo(4f, 9f); horizontalLineTo(14.5f)
                curveTo(17.54f, 9f, 20f, 11.46f, 20f, 14.5f)
                curveTo(20f, 17.54f, 17.54f, 20f, 14.5f, 20f)
                horizontalLineTo(11f)
            }
        }
    }

    val Redo: ImageVector by lazy {
        icon("Redo") {
            strokePath {
                moveTo(15f, 14f); lineTo(20f, 9f); lineTo(15f, 4f)
            }
            strokePath {
                moveTo(20f, 9f); horizontalLineTo(9.5f)
                curveTo(6.46f, 9f, 4f, 11.46f, 4f, 14.5f)
                curveTo(4f, 17.54f, 6.46f, 20f, 9.5f, 20f)
                horizontalLineTo(13f)
            }
        }
    }

    val Share: ImageVector by lazy {
        icon("Share") {
            strokePath {
                moveTo(12f, 2f); verticalLineTo(15f)
                moveTo(16f, 6f); lineTo(12f, 2f); lineTo(8f, 6f)
                moveTo(4f, 12f); verticalLineTo(20f)
                curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f)
                horizontalLineTo(18f)
                curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f)
                verticalLineTo(12f)
            }
        }
    }

    val MoreHorizontal: ImageVector by lazy {
        icon("MoreHorizontal") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 12f)
                moveToRelative(-1.35f, 0f)
                arcToRelative(1.35f, 1.35f, 0f, true, false, 2.7f, 0f)
                arcToRelative(1.35f, 1.35f, 0f, true, false, -2.7f, 0f)
                moveTo(12f, 12f)
                moveToRelative(-1.35f, 0f)
                arcToRelative(1.35f, 1.35f, 0f, true, false, 2.7f, 0f)
                arcToRelative(1.35f, 1.35f, 0f, true, false, -2.7f, 0f)
                moveTo(18f, 12f)
                moveToRelative(-1.35f, 0f)
                arcToRelative(1.35f, 1.35f, 0f, true, false, 2.7f, 0f)
                arcToRelative(1.35f, 1.35f, 0f, true, false, -2.7f, 0f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            strokePath(strokeWidth = 2.0f) {
                moveTo(20f, 6f); lineTo(9f, 17f); lineTo(4f, 12f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            strokePath {
                moveTo(18f, 6f); lineTo(6f, 18f)
                moveTo(6f, 6f); lineTo(18f, 18f)
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            strokePath {
                moveTo(11f, 3f)
                arcToRelative(8f, 8f, 0f, true, false, 0.01f, 0f)
                close()
                moveTo(21f, 21f); lineTo(16.7f, 16.7f)
            }
        }
    }

    val SquarePen: ImageVector by lazy {
        icon("SquarePen") {
            strokePath(strokeWidth = 2.15f) {
                moveTo(12f, 3f); horizontalLineTo(5f)
                curveTo(3.9f, 3f, 3f, 3.9f, 3f, 5f)
                verticalLineTo(19f)
                curveTo(3f, 20.1f, 3.9f, 21f, 5f, 21f)
                horizontalLineTo(19f)
                curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f)
                verticalLineTo(12f)
            }
            strokePath(strokeWidth = 2.15f) {
                moveTo(18.375f, 2.625f)
                curveTo(19.2f, 1.8f, 20.55f, 1.8f, 21.375f, 2.625f)
                curveTo(22.2f, 3.45f, 22.2f, 4.8f, 21.375f, 5.625f)
                lineTo(12.36f, 14.64f)
                lineTo(8.7f, 15.6f)
                lineTo(9.66f, 11.94f)
                close()
            }
        }
    }

    val Pin: ImageVector by lazy {
        icon("Pin") {
            strokePath {
                moveTo(12f, 17f); verticalLineTo(22f)
                moveTo(9f, 10.76f)
                curveTo(9f, 11.45f, 8.55f, 12.15f, 7.89f, 12.55f)
                lineTo(6.11f, 13.45f)
                curveTo(5.45f, 13.85f, 5f, 14.55f, 5f, 15.24f)
                verticalLineTo(16f)
                curveTo(5f, 16.55f, 5.45f, 17f, 6f, 17f)
                horizontalLineTo(18f)
                curveTo(18.55f, 17f, 19f, 16.55f, 19f, 16f)
                verticalLineTo(15.24f)
                curveTo(19f, 14.55f, 18.55f, 13.85f, 17.89f, 13.45f)
                lineTo(16.11f, 12.55f)
                curveTo(15.45f, 12.15f, 15f, 11.45f, 15f, 10.76f)
                verticalLineTo(7f)
                curveTo(15f, 6.45f, 15.45f, 6f, 16f, 6f)
                curveTo(17.1f, 6f, 18f, 5.1f, 18f, 4f)
                curveTo(18f, 2.9f, 17.1f, 2f, 16f, 2f)
                horizontalLineTo(8f)
                curveTo(6.9f, 2f, 6f, 2.9f, 6f, 4f)
                curveTo(6f, 5.1f, 6.9f, 6f, 8f, 6f)
                curveTo(8.55f, 6f, 9f, 6.45f, 9f, 7f)
                close()
            }
        }
    }

    val PinOff: ImageVector by lazy {
        icon("PinOff") {
            strokePath {
                moveTo(2f, 2f); lineTo(22f, 22f)
                moveTo(12f, 17f); verticalLineTo(22f)
                moveTo(9f, 9f); verticalLineTo(10.76f)
                lineTo(5f, 15.24f); verticalLineTo(17f); horizontalLineTo(17f)
                moveTo(15f, 9.34f); verticalLineTo(6f); horizontalLineTo(16f)
                curveTo(17.1f, 6f, 18f, 5.1f, 18f, 4f)
                curveTo(18f, 2.9f, 17.1f, 2f, 16f, 2f)
                horizontalLineTo(7.89f)
            }
        }
    }

    val Trash: ImageVector by lazy {
        icon("Trash") {
            strokePath {
                moveTo(3f, 6f); horizontalLineTo(21f)
                moveTo(19f, 6f); verticalLineTo(20f)
                curveTo(19f, 21.1f, 18.1f, 22f, 17f, 22f)
                horizontalLineTo(7f)
                curveTo(5.9f, 22f, 5f, 21.1f, 5f, 20f)
                verticalLineTo(6f)
                moveTo(8f, 6f); verticalLineTo(4f)
                curveTo(8f, 2.9f, 8.9f, 2f, 10f, 2f)
                horizontalLineTo(14f)
                curveTo(15.1f, 2f, 16f, 2.9f, 16f, 4f)
                verticalLineTo(6f)
                moveTo(10f, 11f); verticalLineTo(17f)
                moveTo(14f, 11f); verticalLineTo(17f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            strokePath {
                moveTo(12f, 9f)
                arcToRelative(3f, 3f, 0f, true, false, 0.01f, 0f)
                close()
            }
            strokePath {
                moveTo(12f, 2f); verticalLineTo(4.2f)
                moveTo(12f, 19.8f); verticalLineTo(22f)
                moveTo(4.93f, 4.93f); lineTo(6.48f, 6.48f)
                moveTo(17.52f, 17.52f); lineTo(19.07f, 19.07f)
                moveTo(2f, 12f); horizontalLineTo(4.2f)
                moveTo(19.8f, 12f); horizontalLineTo(22f)
                moveTo(4.93f, 19.07f); lineTo(6.48f, 17.52f)
                moveTo(17.52f, 6.48f); lineTo(19.07f, 4.93f)
                moveTo(12f, 6.2f)
                arcToRelative(5.8f, 5.8f, 0f, true, false, 0.01f, 0f)
                close()
            }
        }
    }

    val ExternalLink: ImageVector by lazy {
        icon("ExternalLink") {
            strokePath {
                moveTo(15f, 3f); horizontalLineTo(21f); verticalLineTo(9f)
                moveTo(10f, 14f); lineTo(21f, 3f)
                moveTo(18f, 13f); verticalLineTo(19f)
                curveTo(18f, 20.1f, 17.1f, 21f, 16f, 21f)
                horizontalLineTo(5f)
                curveTo(3.9f, 21f, 3f, 20.1f, 3f, 19f)
                verticalLineTo(8f)
                curveTo(3f, 6.9f, 3.9f, 6f, 5f, 6f)
                horizontalLineTo(11f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            strokePath {
                moveTo(5f, 11f); horizontalLineTo(19f)
                curveTo(20.1f, 11f, 21f, 11.9f, 21f, 13f)
                verticalLineTo(20f)
                curveTo(21f, 21.1f, 20.1f, 22f, 19f, 22f)
                horizontalLineTo(5f)
                curveTo(3.9f, 22f, 3f, 21.1f, 3f, 20f)
                verticalLineTo(13f)
                curveTo(3f, 11.9f, 3.9f, 11f, 5f, 11f)
                close()
                moveTo(7f, 11f); verticalLineTo(7f)
                curveTo(7f, 4.24f, 9.24f, 2f, 12f, 2f)
                curveTo(14.76f, 2f, 17f, 4.24f, 17f, 7f)
                verticalLineTo(11f)
            }
        }
    }

    val Sync: ImageVector by lazy {
        icon("Sync") {
            strokePath {
                moveTo(21f, 12f)
                curveTo(21f, 16.97f, 16.97f, 21f, 12f, 21f)
                curveTo(9.05f, 21f, 6.43f, 19.58f, 4.79f, 17.39f)
                moveTo(3f, 12f)
                curveTo(3f, 7.03f, 7.03f, 3f, 12f, 3f)
                curveTo(14.95f, 3f, 17.57f, 4.42f, 19.21f, 6.61f)
                moveTo(3f, 17f); horizontalLineTo(7f); verticalLineTo(21f)
                moveTo(21f, 7f); horizontalLineTo(17f); verticalLineTo(3f)
            }
        }
    }

    val Highlighter: ImageVector by lazy {
        icon("Highlighter") {
            strokePath {
                moveTo(9f, 11f); lineTo(3f, 17f); verticalLineTo(20f); horizontalLineTo(12f); lineTo(15f, 17f)
                moveTo(22f, 12f); lineTo(17.4f, 16.6f)
                curveTo(16.62f, 17.38f, 15.38f, 17.38f, 14.6f, 16.6f)
                lineTo(9.4f, 11.4f)
                curveTo(8.62f, 10.62f, 8.62f, 9.38f, 9.4f, 8.6f)
                lineTo(14f, 4f)
            }
        }
    }

    val Quote: ImageVector by lazy {
        icon("Quote") {
            strokePath {
                moveTo(16f, 3f)
                curveTo(14.9f, 3f, 14f, 3.9f, 14f, 5f)
                verticalLineTo(11f)
                curveTo(14f, 12.1f, 14.9f, 13f, 16f, 13f)
                curveTo(16.55f, 13f, 17f, 13.45f, 17f, 14f)
                verticalLineTo(15f)
                curveTo(17f, 16.1f, 16.1f, 17f, 15f, 17f)
                curveTo(14.45f, 17f, 14f, 17.45f, 14f, 18f)
                verticalLineTo(20f)
                curveTo(14f, 20.55f, 14.45f, 21f, 15f, 21f)
                curveTo(18.31f, 21f, 21f, 18.31f, 21f, 15f)
                verticalLineTo(5f)
                curveTo(21f, 3.9f, 20.1f, 3f, 19f, 3f)
                close()
                moveTo(5f, 3f)
                curveTo(3.9f, 3f, 3f, 3.9f, 3f, 5f)
                verticalLineTo(11f)
                curveTo(3f, 12.1f, 3.9f, 13f, 5f, 13f)
                curveTo(5.55f, 13f, 6f, 13.45f, 6f, 14f)
                verticalLineTo(15f)
                curveTo(6f, 16.1f, 5.1f, 17f, 4f, 17f)
                curveTo(3.45f, 17f, 3f, 17.45f, 3f, 18f)
                verticalLineTo(20f)
                curveTo(3f, 20.55f, 3.45f, 21f, 4f, 21f)
                curveTo(7.31f, 21f, 10f, 18.31f, 10f, 15f)
                verticalLineTo(5f)
                curveTo(10f, 3.9f, 9.1f, 3f, 8f, 3f)
                close()
            }
        }
    }

    val Code: ImageVector by lazy {
        icon("Code") {
            strokePath {
                moveTo(16f, 18f); lineTo(22f, 12f); lineTo(16f, 6f)
                moveTo(8f, 6f); lineTo(2f, 12f); lineTo(8f, 18f)
            }
        }
    }

    // Custom aligned list icons from components/icons.tsx (lines always at y=6, 12, 18)
    val BulletedList: ImageVector by lazy {
        icon("BulletedList") {
            strokePath(strokeWidth = 2.75f) {
                moveTo(4.5f, 6f); horizontalLineToRelative(0.01f)
                moveTo(4.5f, 12f); horizontalLineToRelative(0.01f)
                moveTo(4.5f, 18f); horizontalLineToRelative(0.01f)
            }
            listLines()
        }
    }

    val DashedList: ImageVector by lazy {
        icon("DashedList") {
            strokePath {
                moveTo(3.25f, 6f); horizontalLineToRelative(2.5f)
                moveTo(3.25f, 12f); horizontalLineToRelative(2.5f)
                moveTo(3.25f, 18f); horizontalLineToRelative(2.5f)
            }
            listLines()
        }
    }

    val NumberedList: ImageVector by lazy {
        icon("NumberedList") {
            strokePath(strokeWidth = 1.5f) {
                moveTo(3.6f, 4.2f); horizontalLineToRelative(1.1f); verticalLineToRelative(4.4f)
                moveTo(3.5f, 8.6f); horizontalLineToRelative(2.4f)
                moveTo(6f, 19.7f); horizontalLineTo(3.2f)
                curveTo(3.2f, 18.7f, 5.8f, 17.8f, 5.8f, 16.3f)
                curveTo(5.8f, 14.9f, 3.2f, 14.9f, 3.2f, 15.4f)
            }
            listLines()
        }
    }

    val Indent: ImageVector by lazy {
        icon("Indent") {
            strokePath {
                moveTo(3.5f, 9.25f); lineTo(6.25f, 12f); lineTo(3.5f, 14.75f)
            }
            listLines()
        }
    }

    val Outdent: ImageVector by lazy {
        icon("Outdent") {
            strokePath {
                moveTo(6.25f, 9.25f); lineTo(3.5f, 12f); lineTo(6.25f, 14.75f)
            }
            listLines()
        }
    }

    val CircleChecklist: ImageVector by lazy {
        icon("CircleChecklist") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(5.5f, 6.5f)
                moveToRelative(-3.4f, 0f)
                arcToRelative(3.4f, 3.4f, 0f, true, false, 6.8f, 0f)
                arcToRelative(3.4f, 3.4f, 0f, true, false, -6.8f, 0f)
            }
            strokePath {
                moveTo(5.5f, 14.4f)
                arcToRelative(3.1f, 3.1f, 0f, true, false, 0.01f, 0f)
                close()
                moveTo(13f, 6.5f); horizontalLineToRelative(8f)
                moveTo(13f, 17.5f); horizontalLineToRelative(8f)
            }
        }
    }
}
