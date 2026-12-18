package dev.roxy.kryptonplayer.feature.videopicker.composables.highlights

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Monochrome vector icons for Krypton Player's Highlights feed & curved frosted sub-nav bar.
 */
object HighlightIcons {

    /**
     * Twin 4-point sparkle icon (Google TV Highlights motif) — Filled active variant.
     */
    val HighlightsTwinFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "HighlightsTwinFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            // Primary 4-point star
            path(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(9.5f, 3f)
                curveTo(9.5f, 7.2f, 12.8f, 10.5f, 17f, 10.5f)
                curveTo(12.8f, 10.5f, 9.5f, 13.8f, 9.5f, 18f)
                curveTo(9.5f, 13.8f, 6.2f, 10.5f, 2f, 10.5f)
                curveTo(6.2f, 10.5f, 9.5f, 7.2f, 9.5f, 3f)
                close()
            }
            // Secondary companion sparkle
            path(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(18.5f, 13.5f)
                curveTo(18.5f, 15.6f, 20.1f, 17.2f, 22.2f, 17.2f)
                curveTo(20.1f, 17.2f, 18.5f, 18.8f, 18.5f, 20.9f)
                curveTo(18.5f, 18.8f, 16.9f, 17.2f, 14.8f, 17.2f)
                curveTo(16.9f, 17.2f, 18.5f, 15.6f, 18.5f, 13.5f)
                close()
            }
        }.build()
    }

    /**
     * Twin 4-point sparkle icon — Crisp outline variant for unselected frosted dock state.
     */
    val HighlightsTwinOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "HighlightsTwinOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.65f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9.5f, 3.2f)
                curveTo(9.5f, 7.1f, 12.6f, 10.5f, 16.6f, 10.5f)
                curveTo(12.6f, 10.5f, 9.5f, 13.9f, 9.5f, 17.8f)
                curveTo(9.5f, 13.9f, 6.4f, 10.5f, 2.4f, 10.5f)
                curveTo(6.4f, 10.5f, 9.5f, 7.1f, 9.5f, 3.2f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.5f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(18.5f, 13.6f)
                curveTo(18.5f, 15.6f, 20.0f, 17.1f, 21.8f, 17.1f)
                curveTo(20.0f, 17.1f, 18.5f, 18.6f, 18.5f, 20.6f)
                curveTo(18.5f, 18.6f, 17.0f, 17.1f, 15.2f, 17.1f)
                curveTo(17.0f, 17.1f, 18.5f, 15.6f, 18.5f, 13.6f)
                close()
            }
        }.build()
    }

    /**
     * Stacked cards icon for opening "Related highlights" (matches Google TV Highlights cards).
     */
    val StackedCards: ImageVector by lazy {
        ImageVector.Builder(
            name = "StackedCards",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(7f, 4f)
                horizontalLineTo(17f)
                moveTo(5f, 7.5f)
                horizontalLineTo(19f)
                moveTo(5f, 11f)
                horizontalLineTo(19f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 21f, 13f)
                verticalLineTo(18f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 19f, 20f)
                horizontalLineTo(5f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 3f, 18f)
                verticalLineTo(13f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 5f, 11f)
                close()
            }
        }.build()
    }

    val SparkleStar: ImageVector by lazy {
        ImageVector.Builder(
            name = "SparkleStar",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.White),
                fillAlpha = 1f,
                stroke = null,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(12f, 2f)
                curveTo(12f, 7.52f, 16.48f, 12f, 22f, 12f)
                curveTo(16.48f, 12f, 12f, 16.48f, 12f, 22f)
                curveTo(12f, 16.48f, 7.52f, 12f, 2f, 12f)
                curveTo(7.52f, 12f, 12f, 7.52f, 12f, 2f)
                close()
            }
        }.build()
    }

    val Flame: ImageVector by lazy {
        ImageVector.Builder(
            name = "Flame",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 22f)
                curveTo(16.97f, 22f, 20f, 18.5f, 20f, 14f)
                curveTo(20f, 9.5f, 16f, 6.5f, 14.5f, 2f)
                curveTo(14.5f, 4.5f, 12.5f, 6.5f, 11f, 8f)
                curveTo(9.5f, 9.5f, 8f, 11.5f, 8f, 14f)
                curveTo(8f, 18.5f, 11.03f, 22f, 12f, 22f)
                close()
            }
        }.build()
    }

    val Clapperboard: ImageVector by lazy {
        ImageVector.Builder(
            name = "Clapperboard",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 8f)
                lineTo(20f, 8f)
                lineTo(20f, 19f)
                curveTo(20f, 20.1f, 19.1f, 21f, 18f, 21f)
                lineTo(6f, 21f)
                curveTo(4.9f, 21f, 4f, 20.1f, 4f, 19f)
                close()
                moveTo(4f, 8f)
                lineTo(4f, 5f)
                curveTo(4f, 3.9f, 4.9f, 3f, 6f, 3f)
                lineTo(18f, 3f)
                curveTo(19.1f, 3f, 20f, 3.9f, 20f, 5f)
                lineTo(20f, 8f)
                close()
                moveTo(8.5f, 3f)
                lineTo(10.5f, 8f)
                moveTo(13.5f, 3f)
                lineTo(15.5f, 8f)
            }
        }.build()
    }

    val Newspaper: ImageVector by lazy {
        ImageVector.Builder(
            name = "Newspaper",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(19f, 20f)
                horizontalLineTo(5f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 3f, 18f)
                verticalLineTo(6f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 5f, 4f)
                horizontalLineTo(19f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 21f, 6f)
                verticalLineTo(18f)
                arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 19f, 20f)
                close()
                moveTo(7f, 8f)
                horizontalLineTo(17f)
                moveTo(7f, 12f)
                horizontalLineTo(17f)
                moveTo(7f, 16f)
                horizontalLineTo(13f)
            }
        }.build()
    }

    val PlayRound: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayRound",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.White),
                stroke = null,
            ) {
                moveTo(9f, 6.5f)
                verticalLineTo(17.5f)
                lineTo(17.5f, 12f)
                close()
            }
        }.build()
    }

    val ShareCurve: ImageVector by lazy {
        ImageVector.Builder(
            name = "ShareCurve",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(15f, 8f)
                lineTo(19f, 4f)
                moveTo(19f, 4f)
                horizontalLineTo(14f)
                moveTo(19f, 4f)
                verticalLineTo(9f)
                moveTo(10f, 14f)
                lineTo(4f, 20f)
                moveTo(4f, 15f)
                verticalLineTo(20f)
                horizontalLineTo(9f)
            }
        }.build()
    }

    val CloseCircle: ImageVector by lazy {
        ImageVector.Builder(
            name = "CloseCircle",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(18f, 6f)
                lineTo(6f, 18f)
                moveTo(6f, 6f)
                lineTo(18f, 18f)
            }
        }.build()
    }

    val BestOfTrophyFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "BestOfTrophyFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(6f, 3f)
                horizontalLineTo(18f)
                verticalLineTo(5f)
                horizontalLineTo(21f)
                verticalLineTo(8f)
                curveTo(21f, 10.2f, 19.2f, 12f, 17f, 12f)
                horizontalLineTo(16.6f)
                curveTo(15.8f, 13.7f, 14.3f, 14.9f, 13f, 15.3f)
                verticalLineTo(18.5f)
                horizontalLineTo(16f)
                verticalLineTo(21f)
                horizontalLineTo(8f)
                verticalLineTo(18.5f)
                horizontalLineTo(11f)
                verticalLineTo(15.3f)
                curveTo(9.7f, 14.9f, 8.2f, 13.7f, 7.4f, 12f)
                horizontalLineTo(7f)
                curveTo(4.8f, 12f, 3f, 10.2f, 3f, 8f)
                verticalLineTo(5f)
                horizontalLineTo(6f)
                close()
                moveTo(5f, 7f)
                verticalLineTo(8f)
                curveTo(5f, 9.1f, 5.9f, 10f, 7f, 10f)
                verticalLineTo(7f)
                close()
                moveTo(19f, 7f)
                horizontalLineTo(17f)
                verticalLineTo(10f)
                curveTo(18.1f, 10f, 19f, 9.1f, 19f, 8f)
                close()
            }
        }.build()
    }

    val BestOfTrophyOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "BestOfTrophyOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(7f, 4f)
                horizontalLineTo(17f)
                verticalLineTo(10f)
                curveTo(17f, 12.8f, 14.8f, 15f, 12f, 15f)
                curveTo(9.2f, 15f, 7f, 12.8f, 7f, 10f)
                close()
                moveTo(7f, 6f)
                horizontalLineTo(4f)
                verticalLineTo(8.5f)
                curveTo(4f, 10.2f, 5.3f, 11.5f, 7f, 11.5f)
                moveTo(17f, 6f)
                horizontalLineTo(20f)
                verticalLineTo(8.5f)
                curveTo(20f, 10.2f, 18.7f, 11.5f, 17f, 11.5f)
                moveTo(12f, 15f)
                verticalLineTo(20f)
                moveTo(8.5f, 20f)
                horizontalLineTo(15.5f)
            }
        }.build()
    }
}
