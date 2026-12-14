package com.example.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object QabasatIcons {

  /**
   * Two open cupped hands raised in supplication (dua), palms facing up — filled state.
   * Uses SolidColor(Color.Black) so Material Icon tinting works identically to Icons.Filled.*.
   */
  val DuaHandsFilled: ImageVector by lazy {
    ImageVector.Builder(
      name = "DuaHandsFilled",
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 24f,
      viewportHeight = 24f,
    ).apply {
      val fillBrush = SolidColor(Color.Black)

      // Left cupped palm (palm facing up, thumb outward)
      path(
        fill = fillBrush,
        pathFillType = PathFillType.NonZero,
      ) {
        moveTo(6.5f, 17.0f)
        curveTo(4.5f, 15.5f, 2.9f, 13.1f, 2.3f, 10.3f)
        curveTo(2.0f, 9.0f, 3.3f, 8.3f, 4.2f, 9.3f)
        lineTo(5.2f, 10.5f)
        lineTo(5.0f, 5.8f)
        curveTo(4.9f, 4.4f, 6.5f, 4.3f, 7.0f, 5.4f)
        curveTo(7.5f, 4.0f, 9.2f, 4.1f, 9.5f, 5.5f)
        curveTo(10.0f, 4.8f, 11.2f, 5.3f, 11.1f, 6.7f)
        lineTo(10.8f, 15.8f)
        curveTo(10.8f, 16.5f, 10.6f, 17.0f, 10.5f, 17.0f)
        close()
      }

      // Left wrist cuff
      path(
        fill = fillBrush,
        pathFillType = PathFillType.NonZero,
      ) {
        moveTo(6.6f, 18.4f)
        horizontalLineTo(10.6f)
        verticalLineTo(19.9f)
        curveTo(10.6f, 20.2f, 10.3f, 20.5f, 10.0f, 20.5f)
        horizontalLineTo(7.2f)
        curveTo(6.9f, 20.5f, 6.6f, 20.2f, 6.6f, 19.9f)
        close()
      }

      // Right cupped palm (mirrored)
      path(
        fill = fillBrush,
        pathFillType = PathFillType.NonZero,
      ) {
        moveTo(17.5f, 17.0f)
        curveTo(19.5f, 15.5f, 21.1f, 13.1f, 21.7f, 10.3f)
        curveTo(22.0f, 9.0f, 20.7f, 8.3f, 19.8f, 9.3f)
        lineTo(18.8f, 10.5f)
        lineTo(19.0f, 5.8f)
        curveTo(19.1f, 4.4f, 17.5f, 4.3f, 17.0f, 5.4f)
        curveTo(16.5f, 4.0f, 14.8f, 4.1f, 14.5f, 5.5f)
        curveTo(14.0f, 4.8f, 12.8f, 5.3f, 12.9f, 6.7f)
        lineTo(13.2f, 15.8f)
        curveTo(13.2f, 16.5f, 13.4f, 17.0f, 13.5f, 17.0f)
        close()
      }

      // Right wrist cuff
      path(
        fill = fillBrush,
        pathFillType = PathFillType.NonZero,
      ) {
        moveTo(13.4f, 18.4f)
        horizontalLineTo(17.4f)
        verticalLineTo(19.9f)
        curveTo(17.4f, 20.2f, 17.1f, 20.5f, 16.8f, 20.5f)
        horizontalLineTo(14.0f)
        curveTo(13.7f, 20.5f, 13.4f, 20.2f, 13.4f, 19.9f)
        close()
      }
    }.build()
  }

  /**
   * Two open cupped hands raised in supplication (dua), palms facing up — outlined state.
   */
  val DuaHandsOutlined: ImageVector by lazy {
    ImageVector.Builder(
      name = "DuaHandsOutlined",
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 24f,
      viewportHeight = 24f,
    ).apply {
      val strokeBrush = SolidColor(Color.Black)

      // Left hand outline
      path(
        stroke = strokeBrush,
        strokeLineWidth = 1.65f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
      ) {
        moveTo(6.6f, 20.2f)
        verticalLineTo(17.1f)
        curveTo(4.6f, 15.5f, 3.0f, 13.1f, 2.4f, 10.4f)
        curveTo(2.1f, 9.1f, 3.3f, 8.4f, 4.2f, 9.4f)
        lineTo(5.3f, 10.6f)
        lineTo(5.1f, 5.9f)
        curveTo(5.0f, 4.5f, 6.5f, 4.4f, 7.0f, 5.5f)
        curveTo(7.5f, 4.1f, 9.1f, 4.2f, 9.4f, 5.6f)
        curveTo(9.9f, 4.9f, 11.1f, 5.4f, 11.0f, 6.8f)
        lineTo(10.6f, 20.2f)
        close()
      }

      // Left wrist band line
      path(
        stroke = strokeBrush,
        strokeLineWidth = 1.5f,
        strokeLineCap = StrokeCap.Round,
      ) {
        moveTo(6.6f, 17.6f)
        horizontalLineTo(10.6f)
      }

      // Right hand outline (mirrored)
      path(
        stroke = strokeBrush,
        strokeLineWidth = 1.65f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
      ) {
        moveTo(17.4f, 20.2f)
        verticalLineTo(17.1f)
        curveTo(19.4f, 15.5f, 21.0f, 13.1f, 21.6f, 10.4f)
        curveTo(21.9f, 9.1f, 20.7f, 8.4f, 19.8f, 9.4f)
        lineTo(18.7f, 10.6f)
        lineTo(18.9f, 5.9f)
        curveTo(19.0f, 4.5f, 17.5f, 4.4f, 17.0f, 5.5f)
        curveTo(16.5f, 4.1f, 14.9f, 4.2f, 14.6f, 5.6f)
        curveTo(14.1f, 4.9f, 12.9f, 5.4f, 13.0f, 6.8f)
        lineTo(13.4f, 20.2f)
        close()
      }

      // Right wrist band line
      path(
        stroke = strokeBrush,
        strokeLineWidth = 1.5f,
        strokeLineCap = StrokeCap.Round,
      ) {
        moveTo(13.4f, 17.6f)
        horizontalLineTo(17.4f)
      }
    }.build()
  }
}
