package com.fmyron.exifbox.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import com.fmyron.exifbox.platform.isCouiMaterialSupported
import com.fmyron.exifbox.ui.theme.LocalThemeStyle
import io.github.suqi8.coui.kmp.blur.LayerBackdrop as CouiLayerBackdrop
import io.github.suqi8.coui.kmp.blur.layerBackdrop as couiLayerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop as rememberCouiLayerBackdrop
import io.github.suqi8.coui.kmp.theme.COUITheme
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop as MiuixLayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 控制全站 TopAppBar 是否启用毛玻璃模糊效果（由根装配层提供）。 */
val LocalEnableTopBarBlur = compositionLocalOf { true }

/**
 * 顶栏背景捕获对象。
 *
 * 两套引擎的模糊实现与捕获层互不兼容：Miuix 用 `miuix-blur` 的 `LayerBackdrop` + `progressiveTextureBlur`，
 * COUI 用 `coui-blur` 的 `LayerBackdrop` + `TopAppBarGlow`。这里用 sealed 包装，
 * 让页面只持有「当前风格的 backdrop」，由组件层决定怎么画。
 */
sealed interface AppBackdrop {
    class Miuix(val delegate: MiuixLayerBackdrop) : AppBackdrop
    class Coui(val delegate: CouiLayerBackdrop) : AppBackdrop
}

/**
 * 创建顶栏模糊所需的捕获对象；设备不支持 RuntimeShader 或开关关闭时返回 null
 * （调用方据此退回不透明顶栏）。
 */
@Composable
fun rememberTopBarBackdrop(enabled: Boolean = LocalEnableTopBarBlur.current): AppBackdrop? {
    if (!enabled) return null
    return if (LocalThemeStyle.current.isCoui) {
        if (!isCouiMaterialSupported()) {
            null
        } else {
            // 先铺一层不透明页面底色，确保捕获层 alpha 恒为 1.0：
            // coui-blur 的渐进模糊着色器会对 alpha > 0.0039 的像素做 unpremul（color.rgb / color.a, 1.0），
            // 若背景是透明的，浅色下深色元素会被描粗黑边，深色下白字会被拉成浅灰带。
            val backdropBg = COUITheme.colorScheme.backgroundWithCard
            AppBackdrop.Coui(
                rememberCouiLayerBackdrop(
                    onDraw = {
                        drawRect(backdropBg)
                        drawContent()
                    },
                ),
            )
        }
    } else {
        if (!isRuntimeShaderSupported()) {
            null
        } else {
            AppBackdrop.Miuix(rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface))
        }
    }
}

/**
 * 顶栏背景模糊容器。
 * - Miuix：在下层绘制 `progressiveTextureBlur`（`ProgressiveBlur.Top` 顶强底弱渐进模糊）并用
 *   `clipToBounds()` 限制模糊边界，`TopAppBar` 自身配合透明背景色；
 * - COUI：直接渲染 `content()`，由原生 `CouiTopAppBar`/`CouiSmallTopAppBar` 内置的 `BarClipShape`
 *   自行处理 24dp 凝光渐隐溢出，避免外层 `clipToBounds()` 与额外 `Spacer` 撑高 `topPadding`。
 */
@Composable
fun BlurredTopBarBox(
    backdrop: AppBackdrop?,
    content: @Composable () -> Unit,
) {
    if (backdrop is AppBackdrop.Miuix) {
        val surfaceColor = MiuixTheme.colorScheme.surface
        Box(modifier = Modifier.clipToBounds()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .progressiveTextureBlur(
                        backdrop = backdrop.delegate,
                        shape = RectangleShape,
                        blurRadius = 25f,
                        gradient = ProgressiveBlur.Top,
                        colors = BlurDefaults.blurColors(
                            blendColors = listOf(
                                BlendColorEntry(color = surfaceColor.copy(alpha = 0.8f)),
                            ),
                        ),
                    ),
            )
            content()
        }
    } else {
        content()
    }
}

/** 根据 [backdrop] 解析 `TopAppBar` 背景色：模糊生效时透明，否则使用主题 `surface`。 */
@Composable
fun topBarContainerColor(backdrop: AppBackdrop?): Color {
    return if (backdrop != null) Color.Transparent else MiuixTheme.colorScheme.surface
}

/** 在内容根容器上记录背景供顶栏模糊采样（按当前风格选择对应的捕获实现）。 */
fun Modifier.applyTopBarBackdrop(backdrop: AppBackdrop?): Modifier {
    return when (backdrop) {
        is AppBackdrop.Miuix -> this.layerBackdrop(backdrop.delegate)
        is AppBackdrop.Coui -> this.couiLayerBackdrop(backdrop.delegate)
        null -> this
    }
}
