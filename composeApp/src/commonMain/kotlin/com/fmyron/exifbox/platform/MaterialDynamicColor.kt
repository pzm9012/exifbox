package com.fmyron.exifbox.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 读取系统动态取色种子（Android 12+ 从系统 Monet 调色板提取 primary；其余平台返回 null，回退固定种子色）。
 */
@Composable
expect fun rememberPlatformDynamicSeedColor(isDark: Boolean): Color?
