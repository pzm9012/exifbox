package com.fmyron.exifbox.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.squircle.squircleClip

/**
 * ExifBox 应用图标的跨端矢量绘制组件，与 Android/iOS 启动图标保持一致的几何比例、配色与右下角毛玻璃效果。
 */
@Composable
fun ExifBoxAppIcon(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
) {
    BoxWithConstraints(modifier = modifier.squircleClip(cornerRadius)) {
        val iconSide = if (maxWidth < maxHeight) maxWidth else maxHeight
        val badgeDiameter = iconSide * (320f / 1024f)
        val badgeOffsetX = iconSide * ((754f - 160f) / 1024f)
        val badgeOffsetY = iconSide * ((738f - 160f) / 1024f)
        val blurRadius = iconSide * 0.085f

        // 1. 底层：深石板灰渐变底 + 白色相框卡片 + 山峦/太阳 + 两条元数据信息条 + 徽章投影
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = size.minDimension / 1024f
            drawIconBaseScene(s, size)

            // 徽章柔和投影
            val badgeCenter = Offset(754f * s, 738f * s)
            val badgeRadius = 160f * s
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.70f to Color(0x45090F17),
                        1.0f to Color.Transparent,
                    ),
                    center = Offset(badgeCenter.x, badgeCenter.y + 12f * s),
                    radius = badgeRadius * 1.18f,
                ),
                radius = badgeRadius * 1.18f,
                center = Offset(badgeCenter.x, badgeCenter.y + 12f * s),
            )
        }

        // 2. 右下角真实毛玻璃层：把底层白卡圆角经高斯模糊后裁切到圆形徽章内，再覆科技蓝玻璃渐变
        Box(
            modifier = Modifier
                .offset(x = badgeOffsetX, y = badgeOffsetY)
                .size(badgeDiameter)
                .clip(CircleShape),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .blur(radius = blurRadius, edgeTreatment = BlurredEdgeTreatment.Rectangle),
            ) {
                val fullSide = size.minDimension * (1024f / 320f)
                val s = fullSide / 1024f
                translate(left = -(754f - 160f) * s, top = -(738f - 160f) * s) {
                    drawIconBaseScene(s, Size(fullSide, fullSide))
                }
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val c = Offset(r, r)
                // 左上柔和白雾散射
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x52FFFFFF),
                            0.65f to Color(0x1AFFFFFF),
                            1.0f to Color(0x06FFFFFF),
                        ),
                        center = Offset(c.x - r * 0.26f, c.y - r * 0.21f),
                        radius = r * 1.35f,
                    ),
                    radius = r,
                    center = c,
                )
                // 以 #2B7FFF 为核心的通透科技蓝渐变
                drawCircle(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xFF4BA6FF).copy(alpha = 0.56f),
                            0.5f to Color(0xFF2B7FFF).copy(alpha = 0.62f),
                            1.0f to Color(0xFF1A66DE).copy(alpha = 0.72f),
                        ),
                        start = Offset(r * 0.30f, r * 0.20f),
                        end = Offset(size.width - r * 0.30f, size.height - r * 0.20f),
                    ),
                    radius = r,
                    center = c,
                )
            }
        }

        // 3. 顶层：清晰玻璃高光描边 + 圆润无衬线字母 i
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = size.minDimension / 1024f
            val badgeCenter = Offset(754f * s, 738f * s)
            val badgeRadius = 160f * s
            val badgeTopLeft = Offset(badgeCenter.x - badgeRadius, badgeCenter.y - badgeRadius)
            val badgeBottomRight = Offset(badgeCenter.x + badgeRadius, badgeCenter.y + badgeRadius)

            drawCircle(
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = 0.72f),
                        0.5f to Color(0xFFA8D6FF).copy(alpha = 0.26f),
                        1.0f to Color.White.copy(alpha = 0.42f),
                    ),
                    start = badgeTopLeft,
                    end = badgeBottomRight,
                ),
                radius = badgeRadius - 1.5f * s,
                center = badgeCenter,
                style = Stroke(width = 3f * s),
            )

            // 圆润无衬线字母 i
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
}

private fun DrawScope.drawIconBaseScene(s: Float, fullSize: Size) {
    // 1. 深石板灰左上微亮渐变底色
    drawRect(
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to Color(0xFF313E4E),
                0.48f to Color(0xFF1E2733),
                1.0f to Color(0xFF141B24),
            ),
            start = Offset.Zero,
            end = Offset(fullSize.width, fullSize.height),
        ),
        size = fullSize,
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

    // 5. 底部两条中性灰元数据信息条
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
}
