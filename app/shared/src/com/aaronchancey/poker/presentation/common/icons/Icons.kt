package com.aaronchancey.poker.presentation.common.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object Icons {
    val close: ImageVector by lazy {
        ImageVector.Builder(
            name = "close",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
            .apply {
                path(
                    fill = SolidColor(Color.Black),
                    fillAlpha = 1f,
                    stroke = null,
                    strokeAlpha = 1f,
                    strokeLineWidth = 1f,
                    strokeLineCap = StrokeCap.Butt,
                    strokeLineJoin = StrokeJoin.Bevel,
                    strokeLineMiter = 1f,
                    pathFillType = PathFillType.NonZero,
                ) {
                    moveTo(6.4f, 19f)
                    lineTo(5f, 17.6f)
                    lineTo(10.6f, 12f)
                    lineTo(5f, 6.4f)
                    lineTo(6.4f, 5f)
                    lineTo(12f, 10.6f)
                    lineTo(17.6f, 5f)
                    lineTo(19f, 6.4f)
                    lineTo(13.4f, 12f)
                    lineTo(19f, 17.6f)
                    lineTo(17.6f, 19f)
                    lineTo(12f, 13.4f)
                    lineTo(6.4f, 19f)
                    close()
                }
            }
            .build()
    }

    val resize: ImageVector by lazy {
        ImageVector.Builder(
            name = "resize_window",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
            .apply {
                path(
                    fill = SolidColor(Color.Black),
                    fillAlpha = 1f,
                    stroke = null,
                    strokeAlpha = 1f,
                    strokeLineWidth = 1f,
                    strokeLineCap = StrokeCap.Butt,
                    strokeLineJoin = StrokeJoin.Bevel,
                    strokeLineMiter = 1f,
                    pathFillType = PathFillType.NonZero,
                ) {
                    moveTo(19.6f, 21f)
                    lineTo(3f, 4.42f)
                    lineTo(4.43f, 3f)
                    lineTo(21f, 19.58f)
                    lineTo(19.6f, 21f)
                    close()
                    moveTo(9.58f, 21f)
                    lineTo(3f, 14.43f)
                    lineTo(4.43f, 13f)
                    lineTo(11f, 19.58f)
                    lineTo(9.58f, 21f)
                    close()
                }
            }
            .build()
    }
}
