package com.fmyron.exifbox.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 控制全站 TopAppBar 是否启用毛玻璃模糊效果（由根装配层提供）。 */
val LocalEnableTopBarBlur = compositionLocalOf { true }

/** 创建顶栏模糊所需的 [LayerBackdrop]；设备不支持 RuntimeShader 或开关关闭时返回 null。 */
@Composable
fun rememberTopBarBackdrop(enabled: Boolean = LocalEnableTopBarBlur.current): LayerBackdrop? {
    if (!enabled || !isRuntimeShaderSupported()) return null
    return rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
}

/** 顶栏背景模糊容器：启用模糊时在下层绘制 `textureBlur`，`TopAppBar` 自身需配合透明背景色。 */
@Composable
fun BlurredTopBarBox(
    backdrop: LayerBackdrop?,
    content: @Composable () -> Unit,
) {
    val surfaceColor = MiuixTheme.colorScheme.surface
    Box {
        if (backdrop != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .textureBlur(
                        backdrop = backdrop,
                        shape = RectangleShape,
                        blurRadius = 25f,
                        colors = BlurDefaults.blurColors(
                            blendColors = listOf(
                                BlendColorEntry(color = surfaceColor.copy(alpha = 0.8f)),
                            ),
                        ),
                    ),
            )
        }
        content()
    }
}

/** 根据 [backdrop] 解析 `TopAppBar` 背景色：模糊生效时透明，否则使用主题 `surface`。 */
@Composable
fun topBarContainerColor(backdrop: LayerBackdrop?): Color {
    return if (backdrop != null) Color.Transparent else MiuixTheme.colorScheme.surface
}

/** 在内容根容器上记录背景供顶栏模糊采样。 */
fun Modifier.applyTopBarBackdrop(backdrop: LayerBackdrop?): Modifier {
    return if (backdrop != null) this.layerBackdrop(backdrop) else this
}
