package com.fmyron.exifbox.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 平板/横屏下表单与列表类页面的最大内容列宽，超出后左右留白居中。 */
val MaxContentWidth: Dp = 720.dp

/** 首页居中入口卡片的最大宽度。 */
val MaxCompactCardWidth: Dp = 480.dp

/** 内置相册选择器自适应网格的最小单格边长（360dp 手机起即可显示 3 列，平板/横屏自动增列）。 */
val GalleryGridMinTileSize: Dp = 104.dp

/**
 * 仅避让左右两侧异形屏/挖孔安全区：
 * 避免对底栏或已有顶栏 padding 的容器直接用 `displayCutoutPadding()` 时把顶部挖孔高度误加到上方。
 */
@Composable
fun Modifier.horizontalDisplayCutoutPadding(): Modifier =
    windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))

/**
 * 计算水平安全区（取 Scaffold 横向内边距与异形屏/挖孔安全区的较大值，避免重复累加），
 * 适用于需要铺满宽度的页面（如相册网格、全屏查看器）。
 */
@Composable
fun safeHorizontalPadding(
    scaffoldPadding: PaddingValues,
    baseStart: Dp = 0.dp,
    baseEnd: Dp = 0.dp,
): Pair<Dp, Dp> {
    val layoutDirection = LocalLayoutDirection.current
    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
    val safeStart = maxOf(
        scaffoldPadding.calculateStartPadding(layoutDirection),
        cutoutPadding.calculateStartPadding(layoutDirection),
    )
    val safeEnd = maxOf(
        scaffoldPadding.calculateEndPadding(layoutDirection),
        cutoutPadding.calculateEndPadding(layoutDirection),
    )
    return (safeStart + baseStart) to (safeEnd + baseEnd)
}

/**
 * 计算兼顾水平安全区与大屏最大列宽的左右内边距：
 * - 手机竖屏（可用宽度 <= [maxContentWidth]）时额外留白为 0，与原有布局完全一致；
 * - 平板/折叠屏/横屏下自动在安全区内居中限宽，同时保持 LazyColumn 铺满全屏以支持边缘滑动。
 */
@Composable
fun responsiveHorizontalContentPadding(
    scaffoldPadding: PaddingValues,
    availableWidth: Dp,
    maxContentWidth: Dp = MaxContentWidth,
    baseStart: Dp = 0.dp,
    baseEnd: Dp = 0.dp,
): Pair<Dp, Dp> {
    val (safeStart, safeEnd) = safeHorizontalPadding(scaffoldPadding)
    val innerWidth = (availableWidth - safeStart - safeEnd).coerceAtLeast(0.dp)
    val extra = ((innerWidth - maxContentWidth) / 2).coerceAtLeast(0.dp)
    return (safeStart + baseStart + extra) to (safeEnd + baseEnd + extra)
}
