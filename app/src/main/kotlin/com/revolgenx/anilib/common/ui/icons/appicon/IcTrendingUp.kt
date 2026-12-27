package com.revolgenx.anilib.common.ui.icons.appicon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.ImageVector.Builder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.revolgenx.anilib.common.ui.icons.AppIcons

public val AppIcons.IcTrendingUp: ImageVector
    get() {
        if (_icTrendingUp != null) {
            return _icTrendingUp!!
        }
        _icTrendingUp = Builder(
            name = "IcTrendingUp", defaultWidth = 24.0.dp, defaultHeight = 24.0.dp,
            viewportWidth = 24.0f, viewportHeight = 24.0f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color(0xFF000000)),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                strokeLineMiter = 4.0f
            ) {
                moveTo(3.0f, 17.0f)
                lineTo(9.0f, 11.0f)
                lineTo(13.0f, 15.0f)
                lineTo(21.0f, 7.0f)
                moveTo(15.0f, 7.0f)
                horizontalLineTo(21.0f)
                verticalLineTo(13.0f)
            }
        }.build()
        return _icTrendingUp!!
    }

private var _icTrendingUp: ImageVector? = null
