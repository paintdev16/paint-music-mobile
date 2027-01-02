package com.example.paintmusic.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object PaintIcons {

    private fun strokeIcon(
        name: String,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

    val Home: ImageVector by lazy {
        strokeIcon("Home") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3f, 10.5f)
                lineTo(12f, 3f)
                lineTo(21f, 10.5f)
                moveTo(5.5f, 9f)
                verticalLineTo(20f)
                horizontalLineTo(10f)
                verticalLineTo(14.5f)
                horizontalLineTo(14f)
                verticalLineTo(20f)
                horizontalLineTo(18.5f)
                verticalLineTo(9f)
            }
        }
    }

    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(11f, 4f)
                arcTo(7f, 7f, 0f, true, true, 10.99f, 4f)
                moveTo(16.2f, 16.2f)
                lineTo(20.5f, 20.5f)
            }
        }
    }

    val Library: ImageVector by lazy {
        strokeIcon("Library") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 5f)
                verticalLineTo(19f)
                moveTo(9f, 5f)
                verticalLineTo(19f)
                moveTo(14f, 5f)
                lineTo(20f, 7.5f)
                verticalLineTo(19f)
                lineTo(14f, 19f)
                close()
            }
        }
    }

    val Play: ImageVector by lazy {
        strokeIcon("Play") {
            path(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(7.5f, 4.8f)
                lineTo(19.5f, 12f)
                lineTo(7.5f, 19.2f)
                close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        strokeIcon("Pause") {
            path(fill = SolidColor(Color.White)) {
                moveTo(6.5f, 5f)
                horizontalLineTo(10.5f)
                verticalLineTo(19f)
                horizontalLineTo(6.5f)
                close()
                moveTo(13.5f, 5f)
                horizontalLineTo(17.5f)
                verticalLineTo(19f)
                horizontalLineTo(13.5f)
                close()
            }
        }
    }

    val SkipNext: ImageVector by lazy {
        strokeIcon("SkipNext") {
            path(fill = SolidColor(Color.White)) {
                moveTo(5.5f, 6f)
                lineTo(14.5f, 12f)
                lineTo(5.5f, 18f)
                close()
                moveTo(16.5f, 6f)
                horizontalLineTo(19f)
                verticalLineTo(18f)
                horizontalLineTo(16.5f)
                close()
            }
        }
    }

    val SkipPrevious: ImageVector by lazy {
        strokeIcon("SkipPrevious") {
            path(fill = SolidColor(Color.White)) {
                moveTo(18.5f, 6f)
                lineTo(9.5f, 12f)
                lineTo(18.5f, 18f)
                close()
                moveTo(5f, 6f)
                horizontalLineTo(7.5f)
                verticalLineTo(18f)
                horizontalLineTo(5f)
                close()
            }
        }
    }

    val Shuffle: ImageVector by lazy {
        strokeIcon("Shuffle") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3f, 7f)
                horizontalLineTo(7f)
                lineTo(15f, 17f)
                horizontalLineTo(20.5f)
                moveTo(18f, 14.5f)
                lineTo(20.5f, 17f)
                lineTo(18f, 19.5f)
                moveTo(3f, 17f)
                horizontalLineTo(7f)
                lineTo(9.5f, 13.8f)
                moveTo(12.5f, 10.2f)
                lineTo(15f, 7f)
                horizontalLineTo(20.5f)
                moveTo(18f, 4.5f)
                lineTo(20.5f, 7f)
                lineTo(18f, 9.5f)
            }
        }
    }

    val Repeat: ImageVector by lazy {
        strokeIcon("Repeat") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(17f, 3.5f)
                lineTo(20f, 6.5f)
                lineTo(17f, 9.5f)
                moveTo(4f, 11f)
                verticalLineTo(9f)
                arcTo(2.5f, 2.5f, 0f, false, true, 6.5f, 6.5f)
                horizontalLineTo(20f)
                moveTo(7f, 20.5f)
                lineTo(4f, 17.5f)
                lineTo(7f, 14.5f)
                moveTo(20f, 13f)
                verticalLineTo(15f)
                arcTo(2.5f, 2.5f, 0f, false, true, 17.5f, 17.5f)
                horizontalLineTo(4f)
            }
        }
    }

    val Lyrics: ImageVector by lazy {
        strokeIcon("Lyrics") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5f, 3f)
                horizontalLineTo(19f)
                curveTo(21f, 3f, 21f, 3f, 21f, 5f)
                verticalLineTo(15f)
                curveTo(21f, 17f, 21f, 17f, 19f, 17f)
                horizontalLineTo(10f)
                lineTo(5f, 21f)
                verticalLineTo(17f)
                curveTo(3f, 17f, 3f, 17f, 3f, 15f)
                verticalLineTo(5f)
                curveTo(3f, 3f, 3f, 3f, 5f, 3f)
                moveTo(7f, 8f)
                horizontalLineTo(17f)
                moveTo(7f, 12f)
                horizontalLineTo(14f)
            }
        }
    }

    val Queue: ImageVector by lazy {
        strokeIcon("Queue") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(4f, 6f)
                horizontalLineTo(16f)
                moveTo(4f, 11f)
                horizontalLineTo(16f)
                moveTo(4f, 16f)
                horizontalLineTo(11f)
                moveTo(15f, 14.5f)
                lineTo(20f, 17.5f)
                lineTo(15f, 20.5f)
                close()
            }
        }
    }

    val Volume: ImageVector by lazy {
        strokeIcon("Volume") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3f, 9f)
                horizontalLineTo(7f)
                lineTo(12f, 5f)
                verticalLineTo(19f)
                lineTo(7f, 15f)
                horizontalLineTo(3f)
                close()
                moveTo(15.5f, 9f)
                curveTo(17.2f, 10.7f, 17.2f, 13.3f, 15.5f, 15f)
                moveTo(18.5f, 6f)
                curveTo(21.8f, 9.3f, 21.8f, 14.7f, 18.5f, 18f)
            }
        }
    }

    val Timer: ImageVector by lazy {
        strokeIcon("Timer") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(10f, 2f)
                horizontalLineTo(14f)
                moveTo(12f, 5.5f)
                arcTo(8f, 8f, 0f, true, true, 11.99f, 5.5f)
                moveTo(17.7f, 7.8f)
                lineTo(19.5f, 6f)
                moveTo(12f, 13.5f)
                lineTo(15f, 10.5f)
            }
        }
    }

    val Equalizer: ImageVector by lazy {
        strokeIcon("Equalizer") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(6f, 4f)
                verticalLineTo(20f)
                moveTo(12f, 4f)
                verticalLineTo(20f)
                moveTo(18f, 4f)
                verticalLineTo(20f)
                moveTo(4f, 14f)
                horizontalLineTo(8f)
                moveTo(10f, 9f)
                horizontalLineTo(14f)
                moveTo(16f, 16f)
                horizontalLineTo(20f)
            }
        }
    }

    val HeartOutline: ImageVector by lazy {
        strokeIcon("HeartOutline") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 20.5f)
                curveTo(12f, 20.5f, 4f, 15.2f, 4f, 9.5f)
                arcTo(4.5f, 4.5f, 0f, false, true, 12f, 6.7f)
                arcTo(4.5f, 4.5f, 0f, false, true, 20f, 9.5f)
                curveTo(20f, 15.2f, 12f, 20.5f, 12f, 20.5f)
                close()
            }
        }
    }

    val HeartFilled: ImageVector by lazy {
        strokeIcon("HeartFilled") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 20.8f)
                curveTo(12f, 20.8f, 3.8f, 15.3f, 3.8f, 9.5f)
                arcTo(4.6f, 4.6f, 0f, false, true, 12f, 6.5f)
                arcTo(4.6f, 4.6f, 0f, false, true, 20.2f, 9.5f)
                curveTo(20.2f, 15.3f, 12f, 20.8f, 12f, 20.8f)
                close()
            }
        }
    }

    val MoreVert: ImageVector by lazy {
        strokeIcon("MoreVert") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 5f)
                arcTo(1.6f, 1.6f, 0f, true, true, 11.99f, 5f)
                moveTo(12f, 10.4f)
                arcTo(1.6f, 1.6f, 0f, true, true, 11.99f, 10.4f)
                moveTo(12f, 15.8f)
                arcTo(1.6f, 1.6f, 0f, true, true, 11.99f, 15.8f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        strokeIcon("ChevronDown") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6f, 9f)
                lineTo(12f, 15f)
                lineTo(18f, 9f)
            }
        }
    }

    val ArrowBack: ImageVector by lazy {
        strokeIcon("ArrowBack") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(19f, 12f)
                horizontalLineTo(5f)
                moveTo(11f, 6f)
                lineTo(5f, 12f)
                lineTo(11f, 18f)
            }
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(6f, 6f)
                lineTo(18f, 18f)
                moveTo(18f, 6f)
                lineTo(6f, 18f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        strokeIcon("Plus") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(12f, 5f)
                verticalLineTo(19f)
                moveTo(5f, 12f)
                horizontalLineTo(19f)
            }
        }
    }

    val ArrowUp: ImageVector by lazy {
        strokeIcon("ArrowUp") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6f, 15f)
                lineTo(12f, 9f)
                lineTo(18f, 15f)
            }
        }
    }

    val Trash: ImageVector by lazy {
        strokeIcon("Trash") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 7f)
                horizontalLineTo(20f)
                moveTo(9f, 4f)
                horizontalLineTo(15f)
                moveTo(7f, 7f)
                lineTo(8f, 20f)
                horizontalLineTo(16f)
                lineTo(17f, 7f)
            }
        }
    }

    val MusicNote: ImageVector by lazy {
        strokeIcon("MusicNote") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9f, 18f)
                verticalLineTo(6f)
                lineTo(19f, 4f)
                verticalLineTo(16f)
                moveTo(9f, 18f)
                arcTo(2.5f, 2.5f, 0f, true, true, 4f, 18f)
                arcTo(2.5f, 2.5f, 0f, true, true, 9f, 18f)
                moveTo(19f, 16f)
                arcTo(2.5f, 2.5f, 0f, true, true, 14f, 16f)
                arcTo(2.5f, 2.5f, 0f, true, true, 19f, 16f)
            }
        }
    }

    val Infinity: ImageVector by lazy {
        strokeIcon("Infinity") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(18.178f, 8f)
                curveTo(20.289f, 8f, 22f, 9.79f, 22f, 12f)
                curveTo(22f, 14.21f, 20.289f, 16f, 18.178f, 16f)
                curveTo(14.356f, 16f, 12f, 12f, 12f, 12f)
                curveTo(12f, 12f, 9.644f, 8f, 5.822f, 8f)
                curveTo(3.711f, 8f, 2f, 9.79f, 2f, 12f)
                curveTo(2f, 14.21f, 3.711f, 16f, 5.822f, 16f)
                curveTo(9.644f, 16f, 12f, 12f, 12f, 12f)
                curveTo(12f, 12f, 14.356f, 8f, 18.178f, 8f)
                close()
            }
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 9f)
                arcTo(3f, 3f, 0f, true, true, 11.99f, 9f)
                moveTo(12f, 3.2f)
                verticalLineTo(5.2f)
                moveTo(12f, 18.8f)
                verticalLineTo(20.8f)
                moveTo(3.2f, 12f)
                horizontalLineTo(5.2f)
                moveTo(18.8f, 12f)
                horizontalLineTo(20.8f)
                moveTo(5.8f, 5.8f)
                lineTo(7.2f, 7.2f)
                moveTo(16.8f, 16.8f)
                lineTo(18.2f, 18.2f)
                moveTo(18.2f, 5.8f)
                lineTo(16.8f, 7.2f)
                moveTo(7.2f, 16.8f)
                lineTo(5.8f, 18.2f)
                moveTo(12f, 6.2f)
                arcTo(5.8f, 5.8f, 0f, true, true, 11.99f, 6.2f)
            }
        }
    }

    val Download: ImageVector by lazy {
        strokeIcon("Download") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 4f)
                verticalLineTo(14.5f)
                moveTo(7.5f, 10.5f)
                lineTo(12f, 15f)
                lineTo(16.5f, 10.5f)
                moveTo(4.5f, 17.5f)
                verticalLineTo(19f)
                arcTo(1.5f, 1.5f, 0f, false, false, 6f, 20.5f)
                horizontalLineTo(18f)
                arcTo(1.5f, 1.5f, 0f, false, false, 19.5f, 19f)
                verticalLineTo(17.5f)
            }
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5f, 12.5f)
                lineTo(10f, 17.5f)
                lineTo(19.5f, 7f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        strokeIcon("Refresh") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(19.5f, 12f)
                arcTo(7.5f, 7.5f, 0f, true, true, 17.3f, 6.7f)
                moveTo(19.5f, 4.5f)
                verticalLineTo(8.5f)
                horizontalLineTo(15.5f)
            }
        }
    }

    val ExternalLink: ImageVector by lazy {
        strokeIcon("ExternalLink") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(14f, 4.5f)
                horizontalLineTo(19.5f)
                verticalLineTo(10f)
                moveTo(19.5f, 4.5f)
                lineTo(11f, 13f)
                moveTo(18f, 14f)
                verticalLineTo(18f)
                arcTo(1.5f, 1.5f, 0f, false, true, 16.5f, 19.5f)
                horizontalLineTo(6f)
                arcTo(1.5f, 1.5f, 0f, false, true, 4.5f, 18f)
                verticalLineTo(7.5f)
                arcTo(1.5f, 1.5f, 0f, false, true, 6f, 6f)
                horizontalLineTo(10f)
            }
        }
    }

    val Pin: ImageVector by lazy {
        strokeIcon("Pin") {
            path(
                fill = SolidColor(Color.White),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9f, 4f)
                horizontalLineTo(15f)
                verticalLineTo(5.8f)
                lineTo(13.8f, 7f)
                verticalLineTo(11f)
                lineTo(16f, 13f)
                verticalLineTo(14.5f)
                horizontalLineTo(8f)
                verticalLineTo(13f)
                lineTo(10.2f, 11f)
                verticalLineTo(7f)
                lineTo(9f, 5.8f)
                close()
                moveTo(12f, 14.5f)
                verticalLineTo(20f)
            }
        }
    }

    val Wifi: ImageVector by lazy {
        strokeIcon("Wifi") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(2.5f, 8.8f)
                curveTo(7.8f, 4.2f, 16.2f, 4.2f, 21.5f, 8.8f)
                moveTo(5.8f, 12.6f)
                curveTo(9.4f, 9.4f, 14.6f, 9.4f, 18.2f, 12.6f)
                moveTo(9.1f, 16.3f)
                curveTo(10.8f, 14.8f, 13.2f, 14.8f, 14.9f, 16.3f)
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 18.2f)
                arcTo(1.25f, 1.25f, 0f, true, true, 11.99f, 18.2f)
            }
        }
    }

    val Offline: ImageVector by lazy {
        strokeIcon("Offline") {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6.8f, 17.5f)
                horizontalLineTo(17f)
                arcTo(3.8f, 3.8f, 0f, false, false, 17.4f, 9.9f)
                moveTo(9.8f, 7.6f)
                arcTo(4.6f, 4.6f, 0f, false, true, 15.8f, 10f)
                moveTo(6.8f, 17.5f)
                arcTo(3.6f, 3.6f, 0f, false, true, 6.2f, 10.4f)
                moveTo(4f, 4f)
                lineTo(20f, 20f)
            }
        }
    }

    val ThumbUp: ImageVector by lazy {
        strokeIcon("ThumbUp") {
            path(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(1f, 22f)
                horizontalLineTo(5f)
                verticalLineTo(10f)
                horizontalLineTo(1f)
                close()
                moveTo(23f, 11f)
                curveTo(23f, 9.9f, 22.1f, 9f, 21f, 9f)
                horizontalLineTo(14.69f)
                lineTo(15.64f, 4.43f)
                lineTo(15.67f, 4.11f)
                curveTo(15.67f, 3.7f, 15.5f, 3.32f, 15.23f, 3.05f)
                lineTo(14.17f, 2f)
                lineTo(7.59f, 8.59f)
                curveTo(7.22f, 8.95f, 7f, 9.45f, 7f, 10f)
                verticalLineTo(20f)
                curveTo(7f, 21.1f, 7.9f, 22f, 9f, 22f)
                horizontalLineTo(18f)
                curveTo(18.83f, 22f, 19.54f, 21.5f, 19.84f, 20.78f)
                lineTo(22.86f, 13.73f)
                curveTo(22.95f, 13.5f, 23f, 13.26f, 23f, 13f)
                verticalLineTo(11f)
                close()
            }
        }
    }

}
