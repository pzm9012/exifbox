@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.fmyron.exifbox.app

import androidx.compose.animation.core.SpringSpec
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.ui.theme.LocalThemeStyle
import io.github.suqi8.coui.kmp.anim.COUIMoveEaseEasing
import top.yukonga.miuix.kmp.nav.core.NavCornerClipMode
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavMotion
import top.yukonga.miuix.kmp.nav.transition.NavSettleSpec
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.nav.transition.navGraphicsTransition

/**
 * COUI（ColorOS 17）风格的页面转场。
 *
 * 与 [NavTransitions.MiuixDefault] 的差别只在"观感能分辨、成本又不升"的两处：
 * 1. **被覆盖页**只做四分之一宽度的视差位移，**不做 alpha 淡出**——Miuix 默认会额外压一层透明度，
 *    那是一次全屏离屏合成，我们这里省掉，实心叠压也更接近 ColorOS 的观感；
 * 2. 程序化转场用 300ms 的补间，曲线取 COUI 自己的 `COUIMoveEaseEasing`（cubic-bezier 0.3, 0, 0.1, 1，
 *    与库内 Dialog 进场 / Calendar 翻页同一支），起步比 M3 的 `FastOutSlowInEasing` 更快、更跟手。
 *
 * 新页的位移与默认完全一致（整页从后缘滑入，不做缩放）；手势也保持不变（`dismissDirection`
 * 沿用默认的 `None`）：本项目的预测性返回由 miuix-nav 的 `PredictiveBackHandler` 驱动，
 * 不在这一层开启边缘滑动，避免引入第二套返回手势。
 */
internal val CouiRouteTransition: NavTransition = navGraphicsTransition(
    opaqueDepth = 1f,
    motion = NavMotion(
        programmatic = NavSettleSpec.Tween(
            durationMillis = 300,
            easing = COUIMoveEaseEasing,
        ),
    ),
) { scope ->
    val width = scope.layoutSize.width.toFloat()
    val depth = scope.relativeDepth
    val rtl = scope.layoutDirection == LayoutDirection.Rtl
    // 进页 / 离页时，页面在屏幕上的横向绘制偏移始终朝后缘（LTR 为右侧）。
    val trailing = if (rtl) -1f else 1f
    if (depth <= 0f) {
        translationX = trailing * (-depth).coerceIn(0f, 1f) * width
    } else {
        // 被覆盖页：只位移，不改 alpha（省掉全屏离屏合成）
        translationX = -trailing * depth.coerceIn(0f, 1f) * width * 0.25f
    }
}

/**
 * 从主题的 [MotionScheme.expressive] 里取空间动效参数，避免另编一套时长/曲线。
 *
 * M3 Expressive 的空间动效是欠阻尼弹簧（dampingRatio < 1），而 miuix-nav 的
 * [NavSettleSpec.Spring] 默认禁止过冲；这里按 M3 本意把 `clampOvershoot` 放开，
 * 让页面落位时保留 Expressive 特有的轻微回弹。
 */
private val materialSpatialSpec: NavSettleSpec = run {
    val spec = MotionScheme.expressive().defaultSpatialSpec<Float>()
    if (spec is SpringSpec<*>) {
        NavSettleSpec.Spring(
            dampingRatio = spec.dampingRatio,
            stiffness = spec.stiffness,
            clampOvershoot = spec.dampingRatio >= 1f,
        )
    } else {
        // M3 若换了非弹簧实现，退回 miuix 的默认弹簧，不让转场失效
        NavSettleSpec.Spring()
    }
}

/**
 * Material 3 Expressive 风格的页面转场：**fade-through**。
 *
 * 1. **新页**从下方 12dp 淡入并放大（0.92 → 1.0），不做水平位移——这是 M3 里"切换层级内容"的
 *    标准动效，与 COUI 的横向滑入刻意区分；
 * 2. **被覆盖页**保持原位、不变暗：fade-through 靠新页的 scrim 压住旧页，旧页再动一次纯属浪费；
 * 3. 时长/曲线来自主题的 `MotionScheme.expressive().defaultSpatialSpec()`（见 [materialSpatialSpec]），
 *    与 Material 模式下 `MaterialExpressiveTheme` 的动效同源。
 *
 * 注意：新页使用 alpha 淡入，这是一次全屏离屏合成，比 COUI 那套略贵；重页面（如内置选择器）
 * 仍然靠 `awaitNavigationSettled()` 把内容组合推到动画之后，不受影响。
 */
internal val MaterialRouteTransition: NavTransition = navGraphicsTransition(
    opaqueDepth = 1f,
    motion = NavMotion(programmatic = materialSpatialSpec),
) { scope ->
    val depth = scope.relativeDepth
    if (depth <= 0f) {
        val progress = (-depth).coerceIn(0f, 1f)
        translationY = progress * 12.dp.toPx()
        alpha = 1f - progress
        val scale = 0.92f + 0.08f * (1f - progress)
        scaleX = scale
        scaleY = scale
    }
    // depth > 0：被覆盖页保持不动（fade-through 的旧页由 scrim 压暗）
}

/**
 * 按当前界面风格选择导航转场：COUI、Material 各用自己的一套，Miuix 继续用 miuix-nav 默认。
 *
 * 切换主题会更换 transition 实例，miuix-nav 会重建渲染器——只在设置页切换、返回后生效，
 * 不影响正在进行的转场（切换时页面是静止的）。
 */
@Composable
internal fun rememberThemeRouteTransition(): NavTransition {
    return when {
        LocalThemeStyle.current.isCoui -> CouiRouteTransition
        LocalThemeStyle.current.isMaterial -> MaterialRouteTransition
        else -> NavTransitions.MiuixDefault
    }
}

/**
 * 转场圆角：半径跟随设备屏幕圆角（`rememberNavSystemCornerRadius()`，Android 读 RoundedCorner
 * insets，读不到再退框架 dimen，都没有/非 Android 返回 0 → 等于不裁剪、零成本）。
 *
 * 圆角集合按几何选，不能一刀切：
 * - COUI / Miuix 是横向滑入，转场中只有**前缘两侧**的角会与页面背景相接 → [NavCornerClipMode.Leading]；
 * - Material 是缩放卡片（fade-through），四角都会露出背景 → [NavCornerClipMode.All]。
 *
 * 圆角只在转场过程中生效，停稳的整页不做裁剪（`NavDisplayEffects.shouldClipCornersAt`）。
 */
@Composable
internal fun rememberThemeNavEffects(): NavDisplayEffects {
    val style = LocalThemeStyle.current
    val systemCornerRadius = rememberNavSystemCornerRadius()
    return remember(style, systemCornerRadius) {
        NavDisplayEffects(
            cornerClipRadius = systemCornerRadius,
            cornerClipMode = if (style.isMaterial) NavCornerClipMode.All else NavCornerClipMode.Leading,
        )
    }
}
