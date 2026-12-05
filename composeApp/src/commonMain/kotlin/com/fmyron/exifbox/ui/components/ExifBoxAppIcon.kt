package com.fmyron.exifbox.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.squircle.squircleClip

/**
 * ExifBox 应用图标的跨端矢量绘制组件，与 Android/iOS 启动图标保持一致的几何比例与配色。
 */
@Composable
fun ExifBoxAppIcon(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
) {
    Canvas(modifier = modifier.squircleClip(cornerRadius)) {
        val s = size.minDimension / 1024f

        // 1. 深石板灰左上微亮渐变底色
        drawRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFF313E4E),
                    0.48f to Color(0xFF1E2733),
                    1.0f to Color(0xFF141B24),
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
        )

        // 2. 一体式白色相框卡片（顶部挖空窗口）
        val cardPath = Path().apply {
            fillType = PathFillType.EvenOdd
            addRoundRect(
                RoundRect(
                    rect = Rect(148f * s, 148f * s, 848f * s, 852f * s),
                    cornerRadius = CornerRadius(96f * s, 96f * s),
                ),
            )
            addRoundRect(
                RoundRect(
                    rect = Rect(196f * s, 196f * s, 800f * s, 612f * s),
                    topLeft = CornerRadius(52f * s, 52f * s),
                    topRight = CornerRadius(52f * s, 52f * s),
                    bottomRight = CornerRadius.Zero,
                    bottomLeft = CornerRadius.Zero,
                ),
            )
        }
        drawPath(path = cardPath, color = Color.White)

        // 3. 山峦轮廓
        val mountainPath = Path().apply {
            moveTo(246f * s, 568f * s)
            lineTo(404f * s, 352f * s)
            quadraticTo(422f * s, 328f * s, 440f * s, 352f * s)
            lineTo(530f * s, 474f * s)
            quadraticTo(544f * s, 492f * s, 560f * s, 474f * s)
            lineTo(606f * s, 422f * s)
            quadraticTo(622f * s, 404f * s, 638f * s, 422f * s)
            lineTo(752f * s, 568f * s)
            close()
        }
        drawPath(path = mountainPath, color = Color.White)

        // 4. 太阳
        drawCircle(
            color = Color.White,
            radius = 46f * s,
            center = Offset(614f * s, 316f * s),
        )

        // 5. 底部两条中性灰元数据信息条（上、下、左留白统一为 58px）
        val barColor = Color(0xFF8A95A5)
        drawRoundRect(
            color = barColor,
            topLeft = Offset(206f * s, 670f * s),
            size = Size(316f * s, 44f * s),
            cornerRadius = CornerRadius(22f * s, 22f * s),
        )
        drawRoundRect(
            color = barColor,
            topLeft = Offset(206f * s, 750f * s),
            size = Size(204f * s, 44f * s),
            cornerRadius = CornerRadius(22f * s, 22f * s),
        )

        // 6. 右下角单层科技蓝毛玻璃 i 徽章（直接叠加于完整白色圆角之上）
        val badgeCenter = Offset(754f * s, 738f * s)
        val badgeRadius = 160f * s
        val badgeTopLeft = Offset(badgeCenter.x - badgeRadius, badgeCenter.y - badgeRadius)
        val badgeBottomRight = Offset(badgeCenter.x + badgeRadius, badgeCenter.y + badgeRadius)

        // 徽章柔和投影
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.70f to Color(0x40090F17),
                    1.0f to Color.Transparent,
                ),
                center = Offset(badgeCenter.x, badgeCenter.y + 12f * s),
                radius = badgeRadius * 1.16f,
            ),
            radius = badgeRadius * 1.16f,
            center = Offset(badgeCenter.x, badgeCenter.y + 12f * s),
        )

        val badgeClip = Path().apply {
            addOval(Rect(badgeTopLeft, badgeBottomRight))
        }
        clipPath(badgeClip) {
            // 柔和白雾透底（模拟磨砂玻璃对底层白卡圆角的柔化散射）
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0x48FFFFFF),
                        0.68f to Color(0x14FFFFFF),
                        1.0f to Color(0x05FFFFFF),
                    ),
                    center = Offset(badgeCenter.x - 42f * s, badgeCenter.y - 34f * s),
                    radius = badgeRadius * 1.35f,
                ),
                radius = badgeRadius,
                center = badgeCenter,
            )
            // 以 #2B7FFF 为核心的均匀通透科技蓝渐变
            drawCircle(
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0xFF3E9CFF).copy(alpha = 0.52f),
                        0.5f to Color(0xFF2B7FFF).copy(alpha = 0.58f),
                        1.0f to Color(0xFF1D6EE8).copy(alpha = 0.64f),
                    ),
                    start = Offset(badgeTopLeft.x + 48f * s, badgeTopLeft.y + 32f * s),
                    end = Offset(badgeBottomRight.x - 48f * s, badgeBottomRight.y - 32f * s),
                ),
                radius = badgeRadius,
                center = badgeCenter,
            )
        }

        // 单层毛玻璃细高光描边
        drawCircle(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = 0.62f),
                    0.5f to Color(0xFFA8D6FF).copy(alpha = 0.22f),
                    1.0f to Color.White.copy(alpha = 0.38f),
                ),
                start = badgeTopLeft,
                end = badgeBottomRight,
            ),
            radius = badgeRadius - 1.5f * s,
            center = badgeCenter,
            style = Stroke(width = 3f * s),
        )

        // 7. 圆润无衬线字母 i
        drawCircle(
            color = Color.White,
            radius = 23f * s,
            center = Offset(754f * s, 662f * s),
        )
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(733f * s, 706f * s),
            size = Size(42f * s, 118f * s),
            cornerRadius = CornerRadius(21f * s, 21f * s),
        )
    }
}
